package com.gameplatform.plugin.dnftw.pvf;

import com.gameplatform.plugin.dnftw.gamedb.DbConnection;
import com.gameplatform.plugin.dnftw.gamedb.GameDbManager;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntConsumer;

/**
 * PVF 字典导入与查询（ADR-0009）：解析五类 lst 写入连接源 MySQL 的 dnf_gm_tool 库。
 * 导入前清空重导（源工具行为）；进度按阶段上报。
 */
@Service
@RequiredArgsConstructor
public class PvfDictionaryService {

    private final GameDbManager gameDb;

    /** gm_tool 库独立于五库，按连接参数另建 JdbcTemplate（同服务器） */
    private JdbcTemplate toolDb(DbConnection conn) {
        return gameDb.database(conn, "dnf_gm_tool");
    }

    public void ensureSchema(DbConnection conn) {
        // 先建库（连接池按库名初始化，库不存在会直接失败）
        gameDb.database(conn, "information_schema")
                .execute("CREATE DATABASE IF NOT EXISTS dnf_gm_tool DEFAULT CHARSET utf8");
        JdbcTemplate db = toolDb(conn);
        db.execute("CREATE TABLE IF NOT EXISTS dungeons (" +
                "id INT AUTO_INCREMENT PRIMARY KEY, item_id INT NOT NULL, item_name VARCHAR(128) NULL, " +
                "KEY idx_item (item_id))");
        db.execute("CREATE TABLE IF NOT EXISTS stackables (" +
                "id INT AUTO_INCREMENT PRIMARY KEY, item_id INT NOT NULL, item_name VARCHAR(128) NULL, " +
                "npk_path VARCHAR(255) NULL, frame_no INT NULL, KEY idx_item (item_id))");
        db.execute("CREATE TABLE IF NOT EXISTS equipments (" +
                "id INT AUTO_INCREMENT PRIMARY KEY, item_id INT NOT NULL, item_name VARCHAR(128) NULL, " +
                "npk_path VARCHAR(255) NULL, frame_no INT NULL, KEY idx_item (item_id))");
        db.execute("CREATE TABLE IF NOT EXISTS job_tree (" +
                "id INT AUTO_INCREMENT PRIMARY KEY, job_id INT NOT NULL, job_name VARCHAR(64) NULL, " +
                "parent_id VARCHAR(36) NOT NULL DEFAULT 'root')");
        db.execute("CREATE TABLE IF NOT EXISTS quests (" +
                "id INT AUTO_INCREMENT PRIMARY KEY, quest_index INT NOT NULL, grade VARCHAR(16) NULL, " +
                "quest_name VARCHAR(255) NULL, quest_type VARCHAR(32) NULL, " +
                "quest_items VARCHAR(1024) NULL, quest_items_description VARCHAR(1024) NULL, " +
                "KEY idx_q (quest_index))");
    }

    /** 全量导入。progress：0-100 */
    public Map<String, Integer> importAll(DbConnection conn, String pvfPath, IntConsumer progress)
            throws Exception {
        Map<String, Integer> counts = new HashMap<>();
        ensureSchema(conn);
        try (PvfParser pvf = new PvfParser(pvfPath)) {
            JdbcTemplate db = toolDb(conn);

            counts.put("dungeons", importDungeons(db, pvf));
            progress.accept(20);
            counts.put("stackables", importStackables(db, pvf, p -> progress.accept(20 + p * 30 / 100)));
            progress.accept(50);
            counts.put("equipments", importEquipments(db, pvf, p -> progress.accept(50 + p * 40 / 100)));
            progress.accept(90);
            counts.put("job_tree", importJobTree(db, pvf));
            counts.put("quests", importQuests(db, pvf));
            progress.accept(100);
        }
        return counts;
    }

    // ==================== 各字典解析 ====================

    private int importDungeons(JdbcTemplate db, PvfParser pvf) {
        String lst = pvf.export("dungeon/dungeon.lst");
        if (lst == null) {
            return 0;
        }
        List<Object[]> rows = new ArrayList<>();
        for (String line : lst.split("\r\n|\n")) {
            if (line.isBlank() || line.startsWith("#")) {
                continue;
            }
            String[] arr = line.trim().split("\t");
            if (arr.length < 2) {
                continue;
            }
            Integer id = parseInt(arr[0]);
            if (id == null) {
                continue;
            }
            rows.add(new Object[]{id, clean(arr[1])});
        }
        return replaceAll(db, "dungeons", "item_id, item_name", rows);
    }

    private int importStackables(JdbcTemplate db, PvfParser pvf, IntConsumer progress) {
        return importItems(db, pvf, "stackable", "stackables", progress);
    }

    private int importEquipments(JdbcTemplate db, PvfParser pvf, IntConsumer progress) {
        return importItems(db, pvf, "equipment", "equipments", progress);
    }

    /** lst: id \t 文件路径；文件内容取 [name] / [icon]|[icon mark] */
    private int importItems(JdbcTemplate db, PvfParser pvf, String dir, String table, IntConsumer progress) {
        String lst = pvf.export(dir + "/" + dir + ".lst");
        if (lst == null) {
            return 0;
        }
        List<String> entries = new ArrayList<>();
        for (String line : lst.split("\r\n|\n")) {
            if (line.isBlank() || line.startsWith("#")) {
                continue;
            }
            entries.add(line.trim());
        }
        List<Object[]> rows = new ArrayList<>();
        int i = 0;
        for (String line : entries) {
            String[] arr = line.split("\t");
            if (arr.length < 2) {
                continue;
            }
            Integer id = parseInt(arr[0]);
            String path = clean(arr[1]);
            if (id == null || path.isEmpty()) {
                continue;
            }
            String content = pvf.export(dir + "/" + path);
            if (content == null) {
                continue;
            }
            String name = firstTagValue(content, "[name]");
            if (name == null) {
                continue;
            }
            String[] icon = tagValues(content, "[icon]");
            if (icon.length == 0) {
                icon = tagValues(content, "[icon mark]");
            }
            String npk = icon.length > 0 ? clean(icon[0]) : "";
            Integer frame = icon.length > 1 ? parseInt(clean(icon[1])) : null;
            rows.add(new Object[]{id, name, npk, frame != null ? frame : 0});
            if (++i % 500 == 0) {
                progress.accept(i * 100 / Math.max(entries.size(), 1));
            }
        }
        return replaceAll(db, table, "item_id, item_name, npk_path, frame_no", rows);
    }

    /** 基础职业（character/character.lst：id \t 职业名）；觉醒子级记后续项 */
    private int importJobTree(JdbcTemplate db, PvfParser pvf) {
        String lst = pvf.export("character/character.lst");
        if (lst == null) {
            return 0;
        }
        List<Object[]> rows = new ArrayList<>();
        for (String line : lst.split("\r\n|\n")) {
            if (line.isBlank() || line.startsWith("#")) {
                continue;
            }
            String[] arr = line.trim().split("\t");
            if (arr.length < 2) {
                continue;
            }
            Integer id = parseInt(arr[0]);
            if (id == null) {
                continue;
            }
            rows.add(new Object[]{id, clean(arr[1]), "root"});
        }
        return replaceAll(db, "job_tree", "job_id, job_name, parent_id", rows);
    }

    private int importQuests(JdbcTemplate db, PvfParser pvf) {
        String lst = pvf.export("n_quest/quest.lst");
        if (lst == null) {
            return 0;
        }
        List<Object[]> rows = new ArrayList<>();
        for (String line : lst.split("\r\n|\n")) {
            if (line.isBlank() || line.startsWith("#")) {
                continue;
            }
            String[] arr = line.trim().split("\t");
            if (arr.length < 2) {
                continue;
            }
            Integer index = parseInt(arr[0]);
            String path = clean(arr[1]);
            if (index == null || path.isEmpty()) {
                continue;
            }
            String content = pvf.export("n_quest/" + path);
            if (content == null) {
                continue;
            }
            String gradeTag = firstTagValue(content, "[grade]");
            String typeTag = firstTagValue(content, "[type]");
            String name = firstTagValue(content, "[name]");

            String questItems = "";
            String itemsDesc = "";
            if ("[seeking]".equals(typeTag)) {
                StringBuilder sb = new StringBuilder();
                // [int data] 每行 "itemId	count	..."：行内按 	 拆分、去空串后从 0 起成对（与 C# 一致）
                for (String dataLine : tagValues(content, "[int data]")) {
                    String[] parts = dataLine.replace("`", "").trim().split("	");
                    List<String> nums = new ArrayList<>();
                    for (String part : parts) {
                        String v = part.trim();
                        if (!v.isEmpty() && parseInt(v) != null) {
                            nums.add(v);
                        }
                    }
                    for (int i = 0; i + 1 < nums.size(); i += 2) {
                        Integer itemId = parseInt(nums.get(i));
                        Integer cnt = parseInt(nums.get(i + 1));
                        if (itemId != null && cnt != null && cnt > 0) {
                            if (sb.length() > 0) {
                                sb.append('@');
                            }
                            sb.append(itemId).append('-').append(cnt);
                        }
                    }
                }
                questItems = sb.toString();
            }
            rows.add(new Object[]{index, gradeName(gradeTag), name != null ? name : "",
                    typeName(typeTag), questItems, itemsDesc});
        }
        return replaceAll(db, "quests", "quest_index, grade, quest_name, quest_type, quest_items, quest_items_description", rows);
    }

    // ==================== 查询 ====================

    @Data
    public static class DictItem {
        private int itemId;
        private String name;
        private String kind; // equipment | stackable
    }

    /** 物品搜索（装备+道具合并），邮件/拍卖行选择器共用（轻量，无分页） */
    public List<DictItem> searchItems(DbConnection conn, String keyword, int limit) {
        String like = like(keyword);
        List<DictItem> out = new ArrayList<>(toolDb(conn).query(
                "SELECT item_id, item_name FROM stackables WHERE item_name LIKE ? ORDER BY item_id LIMIT ?",
                (rs, i) -> item(rs.getInt(1), rs.getString(2), "stackable"), like, limit));
        out.addAll(toolDb(conn).query(
                "SELECT item_id, item_name FROM equipments WHERE item_name LIKE ? ORDER BY item_id LIMIT ?",
                (rs, i) -> item(rs.getInt(1), rs.getString(2), "equipment"), like, limit));
        return out;
    }

    private static String like(String keyword) {
        return "%" + (keyword == null ? "" : keyword.trim()) + "%";
    }

    /** 字典条目 VO（kind: equipment | stackable） */
    @Data
    public static class DictItemPage {
        private List<DictItem> records = new ArrayList<>();
        private long total;
        private int page;
        private int size;
    }

    /** 物品字典分页（字典管理页）：kind 可选过滤 equipment/stackable */
    public DictItemPage pageItems(DbConnection conn, String keyword, String kind,
                                  int page, int size) {
        DictItemPage resp = new DictItemPage();
        resp.setPage(page);
        resp.setSize(size);
        String like = like(keyword);
        String table = "equipment".equals(kind) ? "equipments" : "stackables";
        JdbcTemplate db = toolDb(conn);
        Long total = db.queryForObject(
                "SELECT COUNT(*) FROM " + table + " WHERE item_name LIKE ? OR CAST(item_id AS CHAR) LIKE ?",
                Long.class, like, like);
        resp.setTotal(total != null ? total : 0);
        if (resp.getTotal() > 0) {
            resp.setRecords(db.query(
                    "SELECT item_id, item_name FROM " + table +
                            " WHERE item_name LIKE ? OR CAST(item_id AS CHAR) LIKE ? ORDER BY item_id LIMIT ? OFFSET ?",
                    (rs, i) -> {
                        DictItem d = new DictItem();
                        d.setItemId(rs.getInt(1));
                        d.setName(rs.getString(2));
                        d.setKind("equipment".equals(kind) ? "equipment" : "stackable");
                        return d;
                    }, like, like, size, (page - 1) * size));
        }
        return resp;
    }

    public Map<String, Object> status(DbConnection conn) {
        try {
            ensureSchema(conn);
        } catch (Exception ignore) {
            // 库创建失败（如无建库权限）时继续尝试计数，失败记 -1
        }
        JdbcTemplate db = toolDb(conn);
        Map<String, Object> resp = new HashMap<>();
        for (String t : new String[]{"dungeons", "stackables", "equipments", "job_tree", "quests"}) {
            try {
                resp.put(t, db.queryForObject("SELECT COUNT(*) FROM " + t, Long.class));
            } catch (Exception e) {
                resp.put(t, -1L); // 表不存在
            }
        }
        return resp;
    }

    /** 任务字典（道具型任务完成用） */
    public Map<String, Object> searchQuests(DbConnection conn, String keyword, int limit) {
        String like = "%" + (keyword == null ? "" : keyword) + "%";
        List<Map<String, Object>> records = toolDb(conn).query(
                "SELECT quest_index, quest_name, quest_type, quest_items FROM quests " +
                        "WHERE quest_name LIKE ? OR quest_index LIKE ? ORDER BY quest_index LIMIT ?",
                (rs, i) -> {
                    Map<String, Object> m = new HashMap<>();
                    m.put("questIndex", rs.getInt(1));
                    m.put("questName", rs.getString(2));
                    m.put("questType", rs.getString(3));
                    m.put("questItems", rs.getString(4));
                    return m;
                }, like, like, limit);
        Map<String, Object> resp = new HashMap<>();
        resp.put("records", records);
        resp.put("total", records.size());
        return resp;
    }

    /** 取某任务所需道具清单（"id-count@..."），无字典或任务无道具返回空 */
    public List<int[]> questItems(DbConnection conn, int questIndex) {
        List<String> items = toolDb(conn).query(
                "SELECT quest_items FROM quests WHERE quest_index = ?", (rs, i) -> rs.getString(1), questIndex);
        List<int[]> out = new ArrayList<>();
        if (items.isEmpty() || items.get(0) == null || items.get(0).isBlank()) {
            return out;
        }
        for (String pair : items.get(0).split("@")) {
            String[] kv = pair.split("-");
            if (kv.length == 2) {
                Integer id = parseInt(kv[0]);
                Integer cnt = parseInt(kv[1]);
                if (id != null && cnt != null) {
                    out.add(new int[]{id, cnt});
                }
            }
        }
        return out;
    }

    // ==================== 工具 ====================

    private int replaceAll(JdbcTemplate db, String table, String cols, List<Object[]> rows) {
        db.update("DELETE FROM " + table);
        if (rows.isEmpty()) {
            return 0;
        }
        String sql = "INSERT INTO " + table + " (" + cols + ") VALUES (" +
                String.join(", ", java.util.Collections.nCopies(cols.split(",").length, "?")) + ")";
        for (int i = 0; i < rows.size(); i += 500) {
            db.batchUpdate(sql, rows.subList(i, Math.min(i + 500, rows.size())));
        }
        return rows.size();
    }

    private static String clean(String s) {
        // tag10 引用形式：<13::name_0`金币`> → 取反引号内的显示名
        java.util.regex.Matcher m = REF_PATTERN.matcher(s);
        if (m.find() && m.group(1) != null && !m.group(1).isEmpty()) {
            return m.group(1).trim();
        }
        return s.replace("`", "").trim();
    }

    private static final java.util.regex.Pattern REF_PATTERN =
            java.util.regex.Pattern.compile("<\\d+::\\w+`([^`]*)`>");

    /** 取 tag 后到行尾/下一 tag 前的值列表（tag 值为后续行直到下一个 [ 开头的行） */
    private static String[] tagValues(String content, String tag) {
        List<String> values = new ArrayList<>();
        String[] lines = content.split("\r\n|\n");
        for (int i = 0; i < lines.length; i++) {
            if (lines[i].trim().equals(tag)) {
                for (int j = i + 1; j < lines.length; j++) {
                    String l = lines[j].trim();
                    if (l.startsWith("[")) {
                        break;
                    }
                    if (!l.isEmpty()) {
                        values.add(l);
                    }
                }
                break;
            }
        }
        return values.toArray(new String[0]);
    }

    private static String firstTagValue(String content, String tag) {
        String[] v = tagValues(content, tag);
        return v.length > 0 ? clean(v[0]) : null;
    }

    private static String gradeName(String tag) {
        if (tag == null) {
            return "未知";
        }
        return switch (tag) {
            case "[achievement]" -> "成就";
            case "[common unique]" -> "普通";
            case "[epic]" -> "主线";
            case "[daily]" -> "每日";
            case "[urgent]" -> "紧急";
            case "[normaly repeat]" -> "重复";
            case "[training]" -> "修炼";
            default -> "未知";
        };
    }

    private static String typeName(String tag) {
        if (tag == null) {
            return "";
        }
        return switch (tag) {
            case "[condition under clear]" -> "过图";
            case "[seeking]" -> "需要道具";
            default -> "";
        };
    }

    private static DictItem item(int id, String name, String kind) {
        DictItem d = new DictItem();
        d.setItemId(id);
        d.setName(name);
        d.setKind(kind);
        return d;
    }

    private static Integer parseInt(String s) {
        try {
            return Integer.parseInt(s.trim());
        } catch (Exception e) {
            return null;
        }
    }
}
