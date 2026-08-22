package com.gameplatform.plugin.dnftw.service;

import com.gameplatform.plugin.dnftw.gamedb.DbConnection;
import com.gameplatform.plugin.dnftw.gamedb.GameDbManager;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 角色管理 + GM 邮件 + 任务重置 + 物品代码（移植自 biz/gm/service/roles.go、email.go、task.go、gold_init.go）。
 * 多实例改造（ADR-0003）：方法首参为连接上下文。
 */
@Service
@RequiredArgsConstructor
public class RoleService {

    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final Pattern CODE_PATTERN = Pattern.compile("\\[(.*?)]");
    private static final Pattern NAME_PATTERN = Pattern.compile(".*name:(.*)");

    private final GameDbManager gameDb;
    private final PluginLogService logService;

    @Data
    public static class Pvp {
        private int win;
        private int pvpGrade;
        private int pvpPoint;
    }

    @Data
    public static class RoleVO {
        private int mId;
        private int characNo;
        private String characName;
        private int lev;
        private String createTime;
        private int money;
        private int qp;
        private Pvp pvp;
    }

    /** 账号下角色列表（角色名按 latin1 列存 UTF-8 原始字节约定读取，见术语表） */
    public List<RoleVO> getRoles(DbConnection conn, int uid) {
        Integer exists = queryInt(gameDb.dTaiwan(conn), "SELECT UID FROM accounts WHERE UID = ?", uid);
        if (exists == null) {
            throw new IllegalArgumentException("该账号不存在");
        }

        // CAST AS BINARY 直取列内原始字节（BLOB 结果不经过 character_set_results 转换），
        // Java 侧按 UTF-8 解码——游戏库会话编码不稳定（连接池各连接协商结果不一致），
        // CONVERT ... USING 表达式的结果仍会被 results 字符集二次转换成 '?'，二进制旁路可完全规避
        String sql = "SELECT m_id, charac_no, CAST(charac_name AS BINARY) AS charac_name, " +
                "lev, create_time FROM charac_info WHERE m_id = ? AND delete_flag = 0";
        List<RoleVO> result = gameDb.taiwanCain(conn).query(sql, (rs, i) -> {
            RoleVO vo = new RoleVO();
            vo.setMId(rs.getInt("m_id"));
            vo.setCharacNo(rs.getInt("charac_no"));
            // 游戏写入的列可能是"双重编码"（latin1 客户端写入 utf8 列），读取后修复
            vo.setCharacName(repairMojibake(utf8(rs, "charac_name")));
            vo.setLev(rs.getInt("lev"));
            vo.setCreateTime(String.valueOf(rs.getTimestamp("create_time")));
            return vo;
        }, uid);

        for (RoleVO vo : result) {
            vo.setMoney(queryIntOr0(gameDb.taiwanCain2nd(conn),
                    "SELECT money FROM inventory WHERE charac_no = ?", vo.getCharacNo()));
            vo.setQp(queryIntOr0(gameDb.taiwanCain(conn),
                    "SELECT qp FROM charac_quest_shop WHERE charac_no = ?", vo.getCharacNo()));
            Pvp pvp = new Pvp();
            gameDb.taiwanCain(conn).query("SELECT win, pvp_grade, pvp_point FROM pvp_result WHERE charac_no = ?",
                    rs -> {
                        pvp.setWin(rs.getInt("win"));
                        pvp.setPvpGrade(rs.getInt("pvp_grade"));
                        pvp.setPvpPoint(rs.getInt("pvp_point"));
                    }, vo.getCharacNo());
            vo.setPvp(pvp);
        }
        return result;
    }

    /**
     * 按角色名模糊搜索（跨账号）。字节级匹配（CAST AS BINARY LIKE），
     * 同时匹配"干净 UTF-8"与"双重编码"两种列内形态（游戏写入方式不确定，读取侧做同构修复）。
     */
    public Map<String, Object> searchRoles(DbConnection conn, String name, int page, int size) {
        JdbcTemplate db = gameDb.taiwanCain(conn);
        String kw = repairMojibake(name.trim());
        String like = "%" + kw + "%";
        // 双重编码形态的字节：UTF8(latin1(UTF8(kw)))，与 repairMojibake 的解码方向互逆
        String likeDouble = "%" + latin1String(kw.getBytes(StandardCharsets.UTF_8)) + "%";
        String where = " WHERE delete_flag = 0" +
                " AND (CAST(charac_name AS BINARY) LIKE CAST(? AS BINARY)" +
                " OR CAST(charac_name AS BINARY) LIKE CAST(? AS BINARY))";

        Long total = db.queryForObject("SELECT COUNT(*) FROM charac_info" + where,
                Long.class, like, likeDouble);

        String sql = "SELECT m_id, charac_no, CAST(charac_name AS BINARY) AS charac_name, " +
                "lev, create_time FROM charac_info" + where +
                " ORDER BY charac_no LIMIT ? OFFSET ?";
        List<RoleVO> records = db.query(sql, (rs, i) -> {
            RoleVO vo = new RoleVO();
            vo.setMId(rs.getInt("m_id"));
            vo.setCharacNo(rs.getInt("charac_no"));
            vo.setCharacName(repairMojibake(utf8(rs, "charac_name")));
            vo.setLev(rs.getInt("lev"));
            vo.setCreateTime(String.valueOf(rs.getTimestamp("create_time")));
            return vo;
        }, like, likeDouble, size, (page - 1) * size);

        // money/qp/pvp 逐角色补充（搜索结果按页限量，GM 工具并发低，无需批量优化）
        for (RoleVO vo : records) {
            vo.setMoney(queryIntOr0(gameDb.taiwanCain2nd(conn),
                    "SELECT money FROM inventory WHERE charac_no = ?", vo.getCharacNo()));
            vo.setQp(queryIntOr0(gameDb.taiwanCain(conn),
                    "SELECT qp FROM charac_quest_shop WHERE charac_no = ?", vo.getCharacNo()));
            Pvp pvp = new Pvp();
            gameDb.taiwanCain(conn).query("SELECT win, pvp_grade, pvp_point FROM pvp_result WHERE charac_no = ?",
                    rs -> {
                        pvp.setWin(rs.getInt("win"));
                        pvp.setPvpGrade(rs.getInt("pvp_grade"));
                        pvp.setPvpPoint(rs.getInt("pvp_point"));
                    }, vo.getCharacNo());
            vo.setPvp(pvp);
        }

        Map<String, Object> resp = new HashMap<>();
        resp.put("records", records);
        resp.put("total", total);
        resp.put("page", page);
        resp.put("size", size);
        return resp;
    }

    public void updateQp(DbConnection conn, int characNo, int qp, String operator,
                         jakarta.servlet.http.HttpServletRequest request) {
        gameDb.taiwanCain(conn).update("UPDATE charac_quest_shop SET qp = ? WHERE charac_no = ?", qp, characNo);
        logService.operateLog(conn.sourceKey(), operator, "修改QP", "charac_no=" + characNo + ", qp=" + qp, request);
    }

    public void updatePvp(DbConnection conn, int characNo, int win, int pvpGrade, int pvpPoint, String operator,
                          jakarta.servlet.http.HttpServletRequest request) {
        gameDb.taiwanCain(conn).update(
                "UPDATE pvp_result SET win = ?, pvp_grade = ?, pvp_point = ? WHERE charac_no = ?",
                win, pvpGrade, pvpPoint, characNo);
        logService.operateLog(conn.sourceKey(), operator, "修改PVP",
                "charac_no=" + characNo + ", win=" + win + ", grade=" + pvpGrade + ", point=" + pvpPoint, request);
    }

    // ==================== GM 邮件 ====================

    @Data
    public static class EmailReq {
        private int code;              // 物品代码
        private int number;            // 数量
        private int seperateUpgrade;   // 武将锻造等级
        private int upgrade;           // 装备等级
        private boolean isAmplify;     // 是否具有异界属性
        private int amplifyOption;
        private int amplifyValue;
        private int gold;              // 金币
        private boolean sealFlag;      // 是否封装
    }

    /** 发送 GM 邮件：letter + postal 双表（见术语表） */
    public void sendEmail(DbConnection conn, int characNo, EmailReq email, String operator,
                          jakarta.servlet.http.HttpServletRequest request) {
        JdbcTemplate db = gameDb.taiwanCain2nd(conn);
        requireRole(conn, characNo);

        db.update("INSERT INTO letter (charac_no, send_charac_no, send_charac_name, letter_text, stat) " +
                "VALUES (?, 0, 'GM', 'Thanks!', 1)", characNo);
        Integer letterId = queryInt(db,
                "SELECT letter_id FROM letter WHERE charac_no = ? ORDER BY letter_id DESC LIMIT 1", characNo);

        int amplifyOption = email.isAmplify() ? email.getAmplifyOption() : 0;
        int amplifyValue = email.isAmplify() ? email.getAmplifyValue() : 0;

        db.update("INSERT INTO postal (occ_time, send_charac_no, send_charac_name, receive_charac_no, " +
                        "item_id, add_info, letter_id, seperate_upgrade, upgrade, amplify_option, amplify_value, gold, seal_flag) " +
                        "VALUES (?, 0, 'GAME MASTER', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                LocalDateTime.now().format(TS), characNo, email.getCode(), email.getNumber(), letterId,
                email.getSeperateUpgrade(), email.getUpgrade(), amplifyOption, amplifyValue,
                email.getGold(), email.isSealFlag());

        logService.operateLog(conn.sourceKey(), operator, "发送邮件",
                "charac_no=" + characNo + ", item=" + email.getCode() + "x" + email.getNumber()
                        + ", gold=" + email.getGold(), request);
    }

    // ==================== 角色任务 ====================

    public List<Map<String, Object>> getTasks(DbConnection conn, int characNo) {
        requireRole(conn, characNo);
        return gameDb.taiwanCain(conn).queryForList(
                "SELECT charac_no, play_1, play_1_trigger FROM new_charac_quest WHERE charac_no = ?", characNo);
    }

    /** 将所选 play_1 行的所有 play_N_trigger 置 0，使任务可重接 */
    public void resetTasks(DbConnection conn, int characNo, List<Integer> ids, String operator,
                           jakarta.servlet.http.HttpServletRequest request) {
        requireRole(conn, characNo);
        if (ids == null || ids.isEmpty()) {
            throw new IllegalArgumentException("请选择任务");
        }
        StringBuilder sql = new StringBuilder("UPDATE new_charac_quest SET ");
        for (int i = 1; i <= 20; i++) {
            sql.append(i > 1 ? ", " : "").append("play_").append(i).append("_trigger = 0");
        }
        sql.append(" WHERE charac_no = ? AND play_1 = ?");
        for (int id : ids) {
            gameDb.taiwanCain(conn).update(sql.toString(), characNo, id);
        }
        logService.operateLog(conn.sourceKey(), operator, "重置任务", "charac_no=" + characNo + ", ids=" + ids, request);
    }

    // ==================== 物品代码（gold 字典） ====================

    @Data
    public static class GoldItem {
        private int code;
        private String name;
    }

    /**
     * 物品代码列表；表为空时从 resources/gold.txt 导入（源项目 init hook 行为，改为懒加载）。
     * 列内字节形态随导入时会话编码而定（可能"双重编码"，与游戏写入同形态），
     * 读取侧 CAST AS BINARY + repairMojibake 统一修复显示，匹配侧双形态兼容。
     */
    public Map<String, Object> listGold(DbConnection conn, String name, int page, int size) {
        JdbcTemplate db = gameDb.taiwanCain2nd(conn);
        ensureGoldTable(db);

        StringBuilder where = new StringBuilder(" WHERE 1=1");
        List<Object> args = new ArrayList<>();
        if (name != null && !name.isBlank()) {
            String kw = repairMojibake(name.trim());
            where.append(" AND (CAST(name AS BINARY) LIKE CAST(? AS BINARY)" +
                    " OR CAST(name AS BINARY) LIKE CAST(? AS BINARY))");
            args.add("%" + kw + "%");
            args.add("%" + latin1String(kw.getBytes(StandardCharsets.UTF_8)) + "%");
        }
        Long total = db.queryForObject("SELECT COUNT(*) FROM gold" + where, Long.class, args.toArray());

        List<Object> queryArgs = new ArrayList<>(args);
        queryArgs.add(size);
        queryArgs.add((page - 1) * size);
        List<GoldItem> items = db.query(
                "SELECT code, CAST(name AS BINARY) AS name FROM gold" + where + " ORDER BY code LIMIT ? OFFSET ?",
                (rs, i) -> {
                    GoldItem g = new GoldItem();
                    g.setCode(rs.getInt("code"));
                    g.setName(repairMojibake(utf8(rs, "name")));
                    return g;
                }, queryArgs.toArray());

        Map<String, Object> resp = new HashMap<>();
        resp.put("records", items);
        resp.put("total", total);
        resp.put("page", page);
        resp.put("size", size);
        return resp;
    }

    private void ensureGoldTable(JdbcTemplate db) {
        // 源项目 gorm RegTables/AutoMigrate 自动建表（gold.go），Java 侧无 ORM，
        // 显式 CREATE TABLE IF NOT EXISTS 补齐（结构对齐 gorm 模型：id 自增 PK + code + name）
        db.execute("CREATE TABLE IF NOT EXISTS gold (" +
                "id INT AUTO_INCREMENT PRIMARY KEY," +
                "code INT NOT NULL," +
                "name VARCHAR(128) NULL)");
        List<GoldItem> data = readGoldFile();
        if (data.isEmpty()) {
            return;
        }
        Long count = db.queryForObject("SELECT COUNT(*) FROM gold", Long.class);
        if (count != null && count == data.size()) {
            return; // 已导入（编码形态由读取侧 repairMojibake 统一处理，见 listGold）
        }
        // 空表/半截数据（导入中断）：单事务内清空重导，失败整体回滚
        new org.springframework.transaction.support.TransactionTemplate(
                new org.springframework.jdbc.datasource.DataSourceTransactionManager(db.getDataSource()))
                .executeWithoutResult(tx -> {
                    db.update("DELETE FROM gold");
                    db.batchUpdate("INSERT INTO gold (code, name) VALUES (?, ?)", data, 10_000,
                            (ps, g) -> {
                                ps.setInt(1, g.getCode());
                                ps.setString(2, g.getName());
                            });
                });
    }

    private List<GoldItem> readGoldFile() {
        List<GoldItem> list = new ArrayList<>();
        // 必须用插件自身类加载器：ClassPathResource 默认取 Tomcat 线程上下文类加载器（宿主），
        // 看不到插件 JAR 内的 source/gold.txt（PF4J 类加载器隔离陷阱）
        java.io.InputStream in = getClass().getClassLoader().getResourceAsStream("source/gold.txt");
        if (in == null) {
            throw new IllegalStateException("插件 JAR 内缺少 source/gold.txt");
        }
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                Matcher code = CODE_PATTERN.matcher(line);
                if (!code.find()) {
                    continue;
                }
                Integer codeVal = parse(code.group(1));
                if (codeVal == null) {
                    continue;
                }
                Matcher name = NAME_PATTERN.matcher(line);
                if (!name.find()) {
                    continue;
                }
                GoldItem g = new GoldItem();
                g.setCode(codeVal);
                g.setName(name.group(1).trim());
                list.add(g);
            }
        } catch (Exception e) {
            throw new IllegalStateException("读取 gold.txt 失败", e);
        }
        return list;
    }

    private Integer parse(String s) {
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** 列原始字节按 UTF-8 解码（配合 CAST(col AS BINARY)，绕开会话字符集转换） */
    private static String utf8(java.sql.ResultSet rs, String column) throws java.sql.SQLException {
        byte[] bytes = rs.getBytes(column);
        return bytes == null ? null : new String(bytes, StandardCharsets.UTF_8);
    }

    /**
     * MySQL latin1（实为 cp1252 变体）高位区字节→Unicode 映射（0x80-0x9F）。
     * cp1252 已定义位取 cp1252 字符；未定义位（0x81/0x8D/0x8F/0x90/0x9D）恒等映射为
     * C1 控制符——与游戏库 latin1 客户端写入 utf8 列产生的双重编码形态实测一致。
     * Java 自带 Cp1252 编码器无法编码这些控制符（替换为 '?'），故手工建表。
     */
    private static final char[] LATIN1_HIGH = {
            '\u20AC', '\u0081', '\u201A', '\u0192', '\u201E', '\u2026', '\u2020', '\u2021',
            '\u02C6', '\u2030', '\u0160', '\u2039', '\u0152', '\u008D', '\u017D', '\u008F',
            '\u0090', '\u2018', '\u2019', '\u201C', '\u201D', '\u2022', '\u2013', '\u2014',
            '\u02DC', '\u2122', '\u0161', '\u203A', '\u0153', '\u009D', '\u017E', '\u0178'
    };

    /** 反向映射（cp1252 特殊字符 → 字节）；U+0000-U+00FF 恒等映射不入表 */
    private static final Map<Character, Integer> LATIN1_HIGH_REVERSE;

    static {
        Map<Character, Integer> m = new HashMap<>();
        for (int i = 0; i < LATIN1_HIGH.length; i++) {
            char c = LATIN1_HIGH[i];
            if (c < 0x80 || c > 0x9F) { // 未定义位的恒等控制符走恒等路径，无需入表
                m.put(c, 0x80 + i);
            }
        }
        LATIN1_HIGH_REVERSE = Map.copyOf(m);
    }

    /** MySQL latin1 解码：字节 → 字符串（生成双重编码 LIKE 形态用） */
    private static String latin1String(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length);
        for (byte b : bytes) {
            int v = b & 0xFF;
            sb.append(v >= 0x80 && v <= 0x9F ? LATIN1_HIGH[v - 0x80] : (char) v);
        }
        return sb.toString();
    }

    /**
     * MySQL latin1 编码：字符串 → 字节。U+0000-U+00FF 恒等映射（兼容 ISO-8859-1 形态的
     * 控制符），cp1252 特殊字符查表；出现不可映射字符（如正常中日韩文本）返回 null。
     */
    private static byte[] latin1Bytes(String s) {
        byte[] result = new byte[s.length()];
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            int b;
            if (c < 0x100) {
                b = c;
            } else {
                Integer mapped = LATIN1_HIGH_REVERSE.get(c);
                if (mapped == null) {
                    return null;
                }
                b = mapped;
            }
            result[i] = (byte) b;
        }
        return result;
    }

    /**
     * 修复"UTF-8 字节被按 latin1/cp1252 解码"的乱码串（列内双重编码数据，或平台
     * 查询参数解码路径产生的同构形态）。还原为原始字节后按 UTF-8 重解码；
     * 不可逆（含不可映射字符或解码出替换符）时原样返回，避免误伤正常文本。
     */
    static String repairMojibake(String s) {
        if (s == null || s.isEmpty()) {
            return s;
        }
        boolean hasHighLatin1 = false;
        for (char c : s.toCharArray()) {
            if (c >= 0x80 && c <= 0xFF) {
                hasHighLatin1 = true;
                break;
            }
        }
        if (!hasHighLatin1) {
            return s;
        }
        byte[] raw = latin1Bytes(s);
        if (raw == null) {
            return s;
        }
        String repaired = new String(raw, StandardCharsets.UTF_8);
        return repaired.indexOf('\uFFFD') >= 0 ? s : repaired;
    }

    private void requireRole(DbConnection conn, int characNo) {
        Integer exists = queryInt(gameDb.taiwanCain(conn),
                "SELECT charac_no FROM charac_info WHERE charac_no = ?", characNo);
        if (exists == null) {
            throw new IllegalArgumentException("角色不存在");
        }
    }

    private Integer queryInt(JdbcTemplate db, String sql, Object... args) {
        List<Integer> list = db.query(sql, (rs, i) -> rs.getInt(1), args);
        return list.isEmpty() ? null : list.get(0);
    }

    private int queryIntOr0(JdbcTemplate db, String sql, Object... args) {
        Integer v = queryInt(db, sql, args);
        return v != null ? v : 0;
    }
}
