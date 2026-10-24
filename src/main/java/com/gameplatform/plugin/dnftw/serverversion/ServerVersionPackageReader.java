package com.gameplatform.plugin.dnftw.serverversion;

import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Reads and validates the portable server version ZIP format.
 * Every archive has a manifest; only manifest-declared files are materialized.
 */
public class ServerVersionPackageReader {

    public record Limits(int maxEntries, long maxEntryBytes, long maxTotalBytes) {
        public static Limits defaults() {
            return new Limits(5000, 512L * 1024 * 1024, 2L * 1024 * 1024 * 1024);
        }
    }

    private static final String MANIFEST_PATH = "manifest.json";
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final Limits limits;

    public ServerVersionPackageReader(Limits limits) {
        this.limits = limits;
    }

    public ServerVersionPackage read(byte[] archive, String archiveName) throws IOException {
        Path tempArchive = Files.createTempFile("dnf-tw-version-upload-", ".zip");
        try {
            Files.write(tempArchive, archive);
            return read(tempArchive, archiveName);
        } finally {
            Files.deleteIfExists(tempArchive);
        }
    }

    public ServerVersionPackage read(Path archive, String archiveName) throws IOException {
        Path contentDirectory = Files.createTempDirectory("dnf-tw-version-content-");
        try {
            return parse(archive, archiveName, contentDirectory);
        } catch (IOException | RuntimeException e) {
            deleteRecursively(contentDirectory);
            throw e;
        }
    }

    private ServerVersionPackage parse(Path archive, String archiveName,
                                       Path contentDirectory) throws IOException {
        Map<String, Path> entries = unzip(archive, contentDirectory);
        Path manifestPath = entries.remove(MANIFEST_PATH);
        if (manifestPath == null) {
            throw new IllegalArgumentException("版本包缺少 manifest.json");
        }

        ServerVersionManifest manifest = OBJECT_MAPPER.readValue(
                manifestPath.toFile(), ServerVersionManifest.class);
        if (manifest.schemaVersion() != 1) {
            throw new IllegalArgumentException("不支持的 manifest schemaVersion: " + manifest.schemaVersion());
        }
        if (manifest.name() == null || manifest.name().isBlank()) {
            throw new IllegalArgumentException("manifest.name 不能为空");
        }
        if (manifest.files().isEmpty()) {
            throw new IllegalArgumentException("manifest.files 不能为空");
        }

        List<ServerVersionPackage.File> files = new ArrayList<>();
        Set<String> declared = new HashSet<>();
        for (ServerVersionManifest.Entry entry : manifest.files()) {
            ServerVersionCategory category = ServerVersionCategory.fromManifestName(entry.category())
                    .orElseThrow(() -> new IllegalArgumentException(
                            "未知文件类别: " + entry.category()));
            String sourcePath = safeRelativePath(entry.path());
            if (!declared.add(sourcePath)) {
                throw new IllegalArgumentException("manifest 重复声明文件: " + sourcePath);
            }
            if (!sourcePath.startsWith(category.manifestName() + "/")) {
                throw new IllegalArgumentException(
                        "文件路径不属于类别 " + category.manifestName() + ": " + sourcePath);
            }
            Path content = entries.remove(sourcePath);
            if (content == null) {
                throw new IllegalArgumentException("版本包缺少清单文件: " + sourcePath);
            }
            String expectedHash = entry.sha256();
            if (expectedHash == null || expectedHash.isBlank()) {
                throw new IllegalArgumentException("文件缺少 SHA-256: " + sourcePath);
            }
            String actualHash = Sha256.hex(content);
            if (!actualHash.equalsIgnoreCase(expectedHash.trim())) {
                throw new IllegalArgumentException("文件 SHA-256 不匹配: " + sourcePath);
            }
            files.add(new ServerVersionPackage.File(
                    category,
                    sourcePath,
                    targetPath(category, sourcePath),
                    actualHash,
                    content,
                    category.defaultMode()));
        }

        if (!entries.isEmpty()) {
            throw new IllegalArgumentException("版本包包含未声明文件: " + entries.keySet().iterator().next());
        }
        return new ServerVersionPackage(
                archiveName,
                manifest,
                files,
                () -> deleteRecursively(contentDirectory));
    }

    private Map<String, Path> unzip(Path archive, Path contentDirectory) throws IOException {
        Map<String, Path> entries = new HashMap<>();
        long totalBytes = 0;
        int count = 0;
        try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(archive))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (entry.isDirectory()) {
                    continue;
                }
                if (++count > limits.maxEntries()) {
                    throw new IllegalArgumentException("版本包条目数超过限制");
                }
                String name = safeRelativePath(entry.getName());
                Path target = contentDirectory.resolve(name).normalize();
                if (!target.startsWith(contentDirectory.normalize())) {
                    throw new IllegalArgumentException("非法路径: " + name);
                }
                Files.createDirectories(target.getParent());
                long bytes = copyLimited(zip, target, limits.maxEntryBytes());
                totalBytes += bytes;
                if (totalBytes > limits.maxTotalBytes()) {
                    throw new IllegalArgumentException("版本包解压总大小超过限制");
                }
                if (entries.putIfAbsent(name, target) != null) {
                    throw new IllegalArgumentException("版本包包含重复条目: " + name);
                }
            }
        }
        return entries;
    }

    private static long copyLimited(InputStream input, Path target, long maxBytes) throws IOException {
        byte[] buffer = new byte[8192];
        long total = 0;
        try (OutputStream output = Files.newOutputStream(target)) {
            int read;
            while ((read = input.read(buffer)) != -1) {
                total += read;
                if (total > maxBytes) {
                    throw new IllegalArgumentException("单个文件解压大小超过限制");
                }
                output.write(buffer, 0, read);
            }
        }
        return total;
    }

    private static String safeRelativePath(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("路径不能为空");
        }
        String normalized = value.replace('\\', '/');
        if (normalized.isBlank()
                || normalized.startsWith("/")
                || normalized.matches("^[A-Za-z]:/.*")
                || normalized.equals("..")
                || normalized.startsWith("../")
                || normalized.endsWith("/..")
                || normalized.contains("/../")) {
            throw new IllegalArgumentException("非法路径: " + value);
        }
        return normalized;
    }

    private static String targetPath(ServerVersionCategory category, String sourcePath) {
        String relative = sourcePath.substring(category.manifestName().length() + 1);
        return switch (category) {
            case PVF, GAME_BINARY, PRIVATE_KEY, PUBLIC_KEY -> category.defaultTarget();
            case STARTUP_SCRIPT -> category.defaultTarget();
            case DP2 -> "dp/" + relative;
        };
    }

    private static void deleteRecursively(Path directory) throws IOException {
        if (directory == null || !Files.exists(directory)) {
            return;
        }
        try (var paths = Files.walk(directory)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        }
    }
}
