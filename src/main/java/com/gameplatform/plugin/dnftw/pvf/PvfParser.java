package com.gameplatform.plugin.dnftw.pvf;

import java.io.Closeable;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.Charset;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * PVF 容器解析器（ADR-0009，1:1 移植 C# pvfLoaderXinyu.PvfFile）。
 * <p>
 * 三段结构：56 字节头 → 加密目录树 → 加密文件内容。
 * 解密：每 4 字节 ROR32(v ^ 0x81A79011 ^ crc32, 6)；树用头部的 dirTreeChecksum，
 * 文件内容用各自节点的 fileCrc32。路径名 CP949(MS949)，字符串表 BIG5（保留繁体）。
 * <p>
 * 文件内容懒加载：仅 stringtable.bin / n_string.lst 常驻内存，其余按需 seek 读取。
 */
public class PvfParser implements Closeable {

    private static final int PASSWD = 0x81A79011;
    private static final int HEADER_SIZE = 56; // 4 + 0x24 + 4*4
    private static final Charset CP949 = Charset.forName("MS949");
    private static final Charset BIG5 = Charset.forName("Big5");
    private static final Charset GBK = Charset.forName("GBK");

    private final RandomAccessFile file;
    private final int dirTreeLength;
    private final int dirTreeChecksum;
    private final int numFiles;
    /** 全路径（小写）→ 节点 */
    private final Map<String, Node> nodes = new HashMap<>();
    /** stringtable.bin 索引 */
    private final Map<Integer, String> stringBin = new HashMap<>();
    /** n_string.lst：key → 显示名 */
    private final Map<String, String> nString = new HashMap<>();

    private static final class Node {
        int fileLength;
        long fileCrc32;
        int relativeOffset;
        String path;
    }

    public PvfParser(String path) throws IOException {
        file = new RandomAccessFile(path, "r");
        byte[] header = new byte[HEADER_SIZE];
        file.readFully(header);
        // sizeGUID(4) + GUID(0x24) + fileVersion(4)
        dirTreeLength = readIntLE(header, 44);
        dirTreeChecksum = readIntLE(header, 48);
        numFiles = readIntLE(header, 52);

        byte[] tree = new byte[dirTreeLength];
        file.readFully(tree);
        decrypt(tree, dirTreeChecksum);

        int pos = 0;
        for (int i = 0; i < numFiles; i++) {
            Node node = new Node();
            // fileNumber u32
            int pathLength = readIntLE(tree, pos + 4);
            byte[] pathBytes = new byte[pathLength];
            System.arraycopy(tree, pos + 8, pathBytes, 0, pathLength);
            int after = pos + 8 + pathLength;
            node.fileLength = readIntLE(tree, after);
            node.fileCrc32 = readIntLE(tree, after + 4) & 0xFFFFFFFFL;
            node.relativeOffset = readIntLE(tree, after + 8);
            node.path = new String(pathBytes, CP949).replaceAll("\0+$", "")
                    .toLowerCase(Locale.ROOT).trim();
            nodes.put(node.path, node);
            pos += pathLength + 20;
        }

        loadStringTable(readFile("stringtable.bin"));
        loadNStringLst(readFile("n_string.lst"));
    }

    public Map<String, Node> nodes() {
        return nodes;
    }

    public String stringBin(int index) {
        return stringBin.getOrDefault(index, "");
    }

    // ==================== 解密 ====================

    private static void decrypt(byte[] data, long crc32) {
        // C# 是 uint 运算自然回绕；Java 里 0x81A79011 作 int 字面量符号位为 1，
        // 提升 long 会符号扩展污染高位——必须先把全部操作数掩到 32 位
        long crc = crc32 & 0xFFFFFFFFL;
        long passwd = PASSWD & 0xFFFFFFFFL;
        int len = data.length & ~3;
        for (int i = 0; i < len; i += 4) {
            long v = readUIntLE(data, i);
            long r = ror32((v ^ passwd ^ crc) & 0xFFFFFFFFL, 6);
            data[i] = (byte) r;
            data[i + 1] = (byte) (r >>> 8);
            data[i + 2] = (byte) (r >>> 16);
            data[i + 3] = (byte) (r >>> 24);
        }
    }

    private static long ror32(long v, int n) {
        return ((v >>> n) | (v << (32 - n))) & 0xFFFFFFFFL;
    }

    private static int readIntLE(byte[] b, int off) {
        return (b[off] & 0xFF) | ((b[off + 1] & 0xFF) << 8) | ((b[off + 2] & 0xFF) << 16) | (b[off + 3] << 24);
    }

    private static long readUIntLE(byte[] b, int off) {
        return readIntLE(b, off) & 0xFFFFFFFFL;
    }

    // ==================== stringtable / n_string ====================

    private void loadStringTable(byte[] data) {
        if (data == null || data.length < 8) {
            return;
        }
        int count = readIntLE(data, 0);
        for (int i = 0; i < count; i++) {
            int tableOff = i * 4 + 4;
            if (tableOff + 4 > data.length) {
                break;
            }
            int start = readIntLE(data, tableOff);
            int end = tableOff + 8 <= data.length ? readIntLE(data, tableOff + 4) : data.length - 4;
            int len = end - start;
            if (len <= 0 || start + 4 + len > data.length) {
                stringBin.put(i, "");
                continue;
            }
            byte[] s = new byte[len];
            System.arraycopy(data, start + 4, s, 0, len);
            stringBin.put(i, fixCharset(new String(s, BIG5).replaceAll("\0+$", "")));
        }
    }

    private void loadNStringLst(byte[] data) {
        if (data == null || data.length < 12) {
            return;
        }
        if ((data[0] & 0xFF) != 0xB0 || (data[1] & 0xFF) != 0xD0) {
            return; // 魔数 53424
        }
        for (int i = 2; i + 10 <= data.length; i += 10) {
            int key = readIntLE(data, i + 6);
            String fileName = stringBin.get(key);
            if (fileName == null) {
                continue;
            }
            Node node = nodes.get(fileName.toLowerCase(Locale.ROOT).trim());
            if (node == null) {
                continue;
            }
            byte[] content = readFile(node);
            if (content == null) {
                continue;
            }
            String full = new String(content, BIG5).replaceAll("\0+$", "");
            for (String line : full.split("\r\n|\n")) {
                int gt = line.indexOf('>');
                if (gt > 0) {
                    String k = line.substring(0, gt).trim();
                    String v = line.substring(gt + 1).trim();
                    if (!k.isEmpty() && !v.isEmpty()) {
                        nString.put(k, fixCharset(v));
                    }
                }
            }
        }
    }

    // ==================== 文件读取与文本导出 ====================

    /** 按路径读解密后的原始字节（懒加载） */
    public byte[] readFile(String path) {
        Node node = nodes.get(path.toLowerCase(Locale.ROOT).trim());
        return node != null ? readFile(node) : null;
    }

    private byte[] readFile(Node node) {
        if (node.fileLength <= 0) {
            return new byte[0];
        }
        try {
            int computed = (int) ((node.fileLength + 3L) & 0xFFFFFFFCL);
            byte[] buf = new byte[computed];
            synchronized (file) {
                file.seek(HEADER_SIZE + dirTreeLength + node.relativeOffset);
                file.readFully(buf);
            }
            decrypt(buf, node.fileCrc32);
            for (int i = node.fileLength; i < computed; i++) {
                buf[i] = 0;
            }
            if (computed != node.fileLength) {
                byte[] exact = new byte[node.fileLength];
                System.arraycopy(buf, 0, exact, 0, node.fileLength);
                return exact;
            }
            return buf;
        } catch (IOException e) {
            return null;
        }
    }

    /**
     * 导出为可读脚本文本（移植 GetPvfFileByPath 的指示位扫描）。
     * 结构：[2字节头] 后每 5 字节一组：指示位 + int32。
     */
    public String export(String path) {
        byte[] b = readFile(path);
        if (b == null) {
            return null;
        }
        StringBuilder sb = new StringBuilder("#PVF_File\r\n");
        if (b.length >= 7) {
            for (int i = 2; i + 5 <= b.length; i += 5) {
                int tag = b[i] & 0xFF;
                if (tag != 2 && tag != 4 && tag != 5 && tag != 6 && tag != 7 && tag != 8 && tag != 10) {
                    continue;
                }
                int after = readIntLE(b, i + 1);
                switch (tag) {
                    case 2 -> sb.append(after).append('\t');
                    case 4 -> sb.append(Float.intBitsToFloat(after)).append('\t');
                    case 7 -> sb.append('`').append(str(after)).append("`\r\n");
                    case 5 -> sb.append("\r\n").append(str(after)).append("\r\n");
                    case 6, 8 -> sb.append('{').append(tag).append("=`").append(str(after)).append("`}\r\n");
                    case 10 -> {
                        int before = i - 4 >= 0 ? readIntLE(b, i - 4) : 0;
                        String s = str(after);
                        sb.append('<').append(before).append("::").append(s)
                                .append('`').append(nString.getOrDefault(s, "")).append("`>\r\n");
                    }
                    default -> { }
                }
            }
            sb.append("\r\n");
        }
        return sb.toString();
    }

    private String str(int index) {
        return stringBin.getOrDefault(index, "");
    }

    /**
     * 字符集修正（C# 移植）：主流大陆私服的 Script.pvf 是 GBK 重打包版，而 PVF 规范按
     * BIG5 解码。C# 工具的技巧：BIG5 解出的串 -> 按 BIG5 取回原始字节 -> 按 GBK 重解
     * （BIG5 双字节映射近乎双射，作无损中转）。台服原生 BIG5 文件此转换会有个别字形
     * 差异，与源工具行为一致。
     */
    private static String fixCharset(String s) {
        if (s.isEmpty()) {
            return s;
        }
        try {
            return new String(s.getBytes(BIG5), GBK);
        } catch (Exception e) {
            return s;
        }
    }

    @Override
    public void close() throws IOException {
        nodes.clear();
        stringBin.clear();
        nString.clear();
        file.close();
    }
}
