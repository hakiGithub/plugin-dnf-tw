package com.gameplatform.plugin.dnftw.service;

import com.gameplatform.plugin.dnftw.gamedb.DbConnection;
import com.gameplatform.plugin.dnftw.gamedb.GameDbManager;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.security.MessageDigest;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 账号管理（移植自 biz/gm/service/accounts.go）。
 * 多实例改造（ADR-0003）：方法首参为连接上下文，由控制器按 instanceId/profileId 解析传入。
 */
@Service
@RequiredArgsConstructor
public class AccountService {

    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final GameDbManager gameDb;
    private final PluginLogService logService;

    @Data
    public static class AccountVO {
        private Integer uid;
        private String accountName;
        private String qq;
        private long roles;
        private int money;
        private int capacity;
        private int ceraPoint;
        private int cera;
    }

    /** 账号列表（可按 uid 前缀过滤；hasRoles=true 只看有角色的账号） */
    public Map<String, Object> list(DbConnection conn, String uid, boolean hasRoles, int page, int size) {
        JdbcTemplate db = gameDb.dTaiwan(conn);
        StringBuilder where = new StringBuilder(" WHERE 1=1");
        List<Object> args = new ArrayList<>();
        if (uid != null && !uid.isBlank()) {
            where.append(" AND CAST(UID AS CHAR) LIKE ?");
            args.add(uid + "%");
        }
        Long total = db.queryForObject("SELECT COUNT(*) FROM accounts" + where, Long.class, args.toArray());

        StringBuilder sql = new StringBuilder("SELECT UID, accountname, qq FROM accounts")
                .append(where).append(" ORDER BY UID DESC LIMIT ? OFFSET ?");
        List<Object> queryArgs = new ArrayList<>(args);
        queryArgs.add(size);
        queryArgs.add((page - 1) * size);

        List<AccountVO> data = db.query(sql.toString(), (rs, i) -> {
            AccountVO vo = new AccountVO();
            vo.setUid(rs.getInt("UID"));
            vo.setAccountName(rs.getString("accountname"));
            vo.setQq(rs.getString("qq"));
            return vo;
        }, queryArgs.toArray());

        List<AccountVO> result = new ArrayList<>();
        for (AccountVO vo : data) {
            vo.setRoles(countRoles(conn, vo.getUid()));
            if (hasRoles && vo.getRoles() == 0) {
                continue;
            }
            // 新建/外部导入的账号可能尚无 account_cargo 与 cash 行（源项目 gorm Take 未命中记 0，0 值语义）
            List<Map<String, Object>> cargoRows = gameDb.taiwanCain(conn).queryForList(
                    "SELECT money, capacity FROM account_cargo WHERE m_id = ?", vo.getUid());
            if (cargoRows.isEmpty()) {
                vo.setMoney(0);
                vo.setCapacity(0);
            } else {
                Map<String, Object> cargo = cargoRows.get(0);
                vo.setMoney(((Number) cargo.getOrDefault("money", 0)).intValue());
                vo.setCapacity(((Number) cargo.getOrDefault("capacity", 0)).intValue());
            }
            vo.setCeraPoint(queryIntOr0(gameDb.taiwanBilling(conn),
                    "SELECT cera_point FROM cash_cera_point WHERE account = ?", vo.getUid()));
            vo.setCera(queryIntOr0(gameDb.taiwanBilling(conn),
                    "SELECT cera FROM cash_cera WHERE account = ?", vo.getUid()));
            result.add(vo);
        }

        Map<String, Object> resp = new HashMap<>();
        resp.put("records", result);
        resp.put("total", total);
        resp.put("page", page);
        resp.put("size", size);
        return resp;
    }

    public void create(DbConnection conn, String accountName, String password, String qq, String operator,
                       jakarta.servlet.http.HttpServletRequest request) {
        JdbcTemplate db = gameDb.dTaiwan(conn);
        Integer existing = queryInt(db, "SELECT UID FROM accounts WHERE accountname = ?", accountName);
        if (existing != null) {
            throw new IllegalArgumentException("账号已存在");
        }

        Map<String, Object> account = new LinkedHashMap<>();
        account.put("accountname", accountName);
        account.put("password", md5(password));
        account.put("qq", qq);
        insertFillingRequired(db, "accounts", account);
        int uid = queryInt(db, "SELECT UID FROM accounts WHERE accountname = ?", accountName);

        insertFillingRequired(db, "member_info", Map.of("m_id", uid, "user_id", uid));
        insertFillingRequired(db, "member_white_account", Map.of("m_id", uid));

        String now = LocalDateTime.now().format(TS);
        JdbcTemplate billing = gameDb.taiwanBilling(conn);
        insertFillingRequired(billing, "cash_cera", Map.of(
                "account", uid, "cera", 1000, "mod_tran", 0, "mod_date", now, "reg_date", now));
        insertFillingRequired(billing, "cash_cera_point", Map.of(
                "account", uid, "cera_point", 50, "mod_date", now, "reg_date", now));
        insertFillingRequired(gameDb.taiwanCain2nd(conn), "member_avatar_coin", Map.of("m_id", uid));
        insertFillingRequired(gameDb.taiwanLogin(conn), "member_login", Map.of("m_id", uid));

        logService.operateLog(conn.sourceKey(), operator, "创建账号", accountName + "(uid=" + uid + ")", request);
    }

    public void update(DbConnection conn, int uid, String qq, String operator,
                       jakarta.servlet.http.HttpServletRequest request) {
        JdbcTemplate db = gameDb.dTaiwan(conn);
        requireAccount(db, uid);
        db.update("UPDATE accounts SET qq = ? WHERE UID = ?", qq, uid);
        logService.operateLog(conn.sourceKey(), operator, "修改账号", "uid=" + uid, request);
    }

    public void delete(DbConnection conn, int uid, String operator,
                       jakarta.servlet.http.HttpServletRequest request) {
        JdbcTemplate db = gameDb.dTaiwan(conn);
        requireAccount(db, uid);
        if (countRoles(conn, uid) != 0) {
            throw new IllegalArgumentException("该账号存在角色，无法删除");
        }
        db.update("DELETE FROM accounts WHERE UID = ?", uid);
        db.update("DELETE FROM member_info WHERE m_id = ?", uid);
        db.update("DELETE FROM member_white_account WHERE m_id = ?", uid);
        gameDb.taiwanBilling(conn).update("DELETE FROM cash_cera WHERE account = ?", uid);
        gameDb.taiwanBilling(conn).update("DELETE FROM cash_cera_point WHERE account = ?", uid);
        gameDb.taiwanCain2nd(conn).update("DELETE FROM member_avatar_coin WHERE m_id = ?", uid);
        gameDb.taiwanLogin(conn).update("DELETE FROM member_login WHERE m_id = ?", uid);
        logService.operateLog(conn.sourceKey(), operator, "删除账号", "uid=" + uid, request);
    }

    public void changePassword(DbConnection conn, int uid, String password, String operator,
                               jakarta.servlet.http.HttpServletRequest request) {
        JdbcTemplate db = gameDb.dTaiwan(conn);
        requireAccount(db, uid);
        db.update("UPDATE accounts SET password = ? WHERE UID = ?", md5(password), uid);
        logService.operateLog(conn.sourceKey(), operator, "修改密码", "uid=" + uid, request);
    }

    /**
     * 充值：直接设置 cera / cera_point 值（源项目语义，非增量）。
     * option=cera 写 cash_cera.cera；option=cera_point 写 cash_cera_point.cera_point。
     */
    public void recharge(DbConnection conn, int uid, String option, int value, int number, String operator,
                         jakarta.servlet.http.HttpServletRequest request) {
        requireAccount(gameDb.dTaiwan(conn), uid);
        int action;
        if ("cera".equals(option)) {
            gameDb.taiwanBilling(conn).update("UPDATE cash_cera SET cera = ? WHERE account = ?", value, uid);
            action = PluginLogService.ACTION_RECHARGE_CERA;
        } else if ("cera_point".equals(option)) {
            gameDb.taiwanBilling(conn).update("UPDATE cash_cera_point SET cera_point = ? WHERE account = ?", value, uid);
            action = PluginLogService.ACTION_RECHARGE_CERA_POINT;
        } else {
            throw new IllegalArgumentException("无效的充值类型: " + option);
        }
        logService.rechargeLog(conn.sourceKey(), uid, action, number > 0 ? number : value, request);
        logService.operateLog(conn.sourceKey(), operator, "充值", "uid=" + uid + ", " + option + "=" + value, request);
    }

    /** 重置创建角色次数限制 */
    public void resetCreateCharac(DbConnection conn, int uid, String operator,
                                  jakarta.servlet.http.HttpServletRequest request) {
        JdbcTemplate db = gameDb.dTaiwan(conn);
        requireAccount(db, uid);
        db.update("DELETE FROM limit_create_character WHERE m_id = ?", uid);
        insertFillingRequired(db, "limit_create_character", Map.of(
                "m_id", uid, "count", 0, "last_access_time", LocalDateTime.now().format(TS)));
        logService.operateLog(conn.sourceKey(), operator, "重置建角色", "uid=" + uid, request);
    }

    /**
     * 插入一行并自动补齐表中 NOT NULL 且无默认值的列。不同私服发行版 schema 有差异
     * （如 d_taiwan.accounts 的 VIP 列），源项目 gorm 模型仅声明最小列集依赖 DB 默认值，
     * 遇到该约束即报 "Field 'X' doesn't have a default value"。补值规则：数值型填 0、
     * 字符型填空串、日期时间型填当前时间；调用方显式给出的值优先。
     */
    private static void insertFillingRequired(JdbcTemplate db, String table, Map<String, Object> values) {
        // 列名统一小写比较/生成（MySQL DML 列名不区分大小写，避免 "VIP"/"vip" 重复列）
        Map<String, Object> row = new LinkedHashMap<>();
        values.forEach((k, v) -> row.put(k.toLowerCase(), v));
        db.query("SELECT column_name, data_type FROM information_schema.columns " +
                        "WHERE table_schema = DATABASE() AND table_name = ? " +
                        "AND is_nullable = 'NO' AND column_default IS NULL " +
                        "AND extra NOT LIKE '%auto_increment%' AND extra NOT LIKE '%GENERATED%'",
                (org.springframework.jdbc.core.RowCallbackHandler) rs -> {
                    String col = rs.getString(1).toLowerCase();
                    if (!row.containsKey(col)) {
                        row.put(col, zeroValue(rs.getString(2)));
                    }
                },
                table);

        String cols = String.join(", ", row.keySet());
        String marks = String.join(", ", java.util.Collections.nCopies(row.size(), "?"));
        db.update("INSERT INTO " + table + " (" + cols + ") VALUES (" + marks + ")", row.values().toArray());
    }

    /** NOT NULL 无默认值列的类型化补值（information_schema.DATA_TYPE → 零值） */
    private static Object zeroValue(String dataType) {
        if (dataType == null) {
            return "";
        }
        return switch (dataType) {
            case "tinyint", "smallint", "mediumint", "int", "integer", "bigint",
                    "decimal", "numeric", "float", "double", "bit" -> 0;
            case "date", "datetime", "timestamp", "time", "year" -> LocalDateTime.now().format(TS);
            default -> ""; // char/varchar/text/enum/set 等
        };
    }

    private long countRoles(DbConnection conn, int uid) {
        Long n = gameDb.taiwanCain(conn).queryForObject(
                "SELECT COUNT(*) FROM charac_info WHERE m_id = ? AND delete_flag = 0", Long.class, uid);
        return n != null ? n : 0;
    }

    private void requireAccount(JdbcTemplate db, int uid) {
        Integer exists = queryInt(db, "SELECT UID FROM accounts WHERE UID = ?", uid);
        if (exists == null) {
            throw new IllegalArgumentException("账号不存在");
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

    static String md5(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            byte[] digest = md.digest(input.getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (byte b : digest) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException("MD5 计算失败", e);
        }
    }

    @SuppressWarnings("unused")
    private static Timestamp now() {
        return Timestamp.valueOf(LocalDateTime.now());
    }
}
