package com.gameplatform.plugin.dnftw.service;

import com.gameplatform.plugin.dnftw.gamedb.DbConnection;
import com.gameplatform.plugin.dnftw.gamedb.GameDbManager;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * C# GM 工具（AY.DNF.GMTool）移植的超管功能（ADR-0006/0007）：
 * 角色资源充值（增量）、属性工具箱、转职/觉醒、全图地狱、清理三件套、
 * 删除/恢复角色（仅 delete_flag，ADR-0007）、释放已删角色名、邮件软删。
 */
@Service
@RequiredArgsConstructor
public class GmToolService {

    private final GameDbManager gameDb;
    private final PluginLogService logService;

    // ==================== 角色资源充值（增量，ADR-0006） ====================

    /**
     * 角色级资源充值。type：
     * gold(inventory.money) / sp(skill.remain_sp+remain_sp_2nd) / tp(skill.remain_sfp_1st+remain_sfp_2nd)
     * / qp(charac_quest_shop.qp) / win(pvp_result.win) / pvp_point(pvp_result.pvp_point)
     */
    public void grant(DbConnection conn, int characNo, String type, int amount, String operator,
                      jakarta.servlet.http.HttpServletRequest request) {
        if (amount == 0) {
            throw new IllegalArgumentException("增量不能为 0");
        }
        JdbcTemplate cain = gameDb.taiwanCain(conn);
        JdbcTemplate cain2nd = gameDb.taiwanCain2nd(conn);
        switch (type) {
            case "gold" -> cain2nd.update(
                    "UPDATE inventory SET money = money + ? WHERE charac_no = ?", amount, characNo);
            case "sp" -> cain2nd.update(
                    "UPDATE skill SET remain_sp = remain_sp + ?, remain_sp_2nd = remain_sp_2nd + ? WHERE charac_no = ?",
                    amount, amount, characNo);
            case "tp" -> cain2nd.update(
                    "UPDATE skill SET remain_sfp_1st = remain_sfp_1st + ?, remain_sfp_2nd = remain_sfp_2nd + ? WHERE charac_no = ?",
                    amount, amount, characNo);
            case "qp" -> cain.update(
                    "UPDATE charac_quest_shop SET qp = qp + ? WHERE charac_no = ?", amount, characNo);
            case "win" -> cain.update(
                    "UPDATE pvp_result SET win = win + ? WHERE charac_no = ?", amount, characNo);
            case "pvp_point" -> cain.update(
                    "UPDATE pvp_result SET pvp_point = pvp_point + ? WHERE charac_no = ?", amount, characNo);
            default -> throw new IllegalArgumentException("无效的资源类型: " + type);
        }
        logService.operateLog(conn.sourceKey(), operator, "资源充值",
                "charac_no=" + characNo + ", " + type + " +" + amount, request);
    }

    // ==================== 属性工具箱 ====================

    /** item: slot(左右槽双开) / weight(无限负重) / expert(副职满级) / equip_level(解除装备上限) */
    public void boost(DbConnection conn, int characNo, String item, String operator,
                      jakarta.servlet.http.HttpServletRequest request) {
        JdbcTemplate cain = gameDb.taiwanCain(conn);
        switch (item) {
            case "slot" -> cain.update(
                    "UPDATE charac_stat SET add_slot_flag = 3 WHERE charac_no = ?", characNo);
            case "weight" -> cain.update(
                    "UPDATE charac_info SET inven_weight = 99999999 WHERE charac_no = ?", characNo);
            case "expert" -> cain.update(
                    "UPDATE charac_stat SET expert_job_exp = 99999999 WHERE charac_no = ?", characNo);
            case "equip_level" -> cain.update(
                    "UPDATE charac_manage_info SET max_equip_level = 255 WHERE charac_no = ?", characNo);
            default -> throw new IllegalArgumentException("无效的工具项: " + item);
        }
        logService.operateLog(conn.sourceKey(), operator, "属性工具箱",
                "charac_no=" + characNo + ", " + item, request);
    }

    // ==================== 转职 / 觉醒 ====================

    /**
     * 转职/觉醒：job=基础职业 id，growType=觉醒职业 id（0=未转职）。
     * C# 规则：lev &lt; 50 时 grow_type 强制 0。
     */
    public void changeJob(DbConnection conn, int characNo, int job, int growType, String operator,
                          jakarta.servlet.http.HttpServletRequest request) {
        JdbcTemplate cain = gameDb.taiwanCain(conn);
        Integer lev = queryInt(cain, "SELECT lev FROM charac_info WHERE charac_no = ?", characNo);
        if (lev == null) {
            throw new IllegalArgumentException("角色不存在");
        }
        int grow = lev < 50 ? 0 : growType;
        cain.update("UPDATE charac_info SET job = ?, grow_type = ? WHERE charac_no = ?",
                job, grow, characNo);
        logService.operateLog(conn.sourceKey(), operator, "转职/觉醒",
                "charac_no=" + characNo + ", job=" + job + ", grow_type=" + grow
                        + (lev < 50 && growType != 0 ? "（lev<50 强制未觉醒）" : ""), request);
    }

    // ==================== 全图地狱 ====================

    /**
     * 将账号现有地下城解锁记录的全部难度升级为 3（地狱）。
     * 不依赖 dungeon 字典：直接改写 member_dungeon.dungeon 中已有条目的难度位。
     */
    public int hellDungeon(DbConnection conn, int uid, String operator,
                           jakarta.servlet.http.HttpServletRequest request) {
        JdbcTemplate cain = gameDb.taiwanCain(conn);
        List2 rows = new List2();
        cain.query("SELECT m_id, dungeon FROM member_dungeon WHERE m_id = ?", rs -> {
            rows.mid = rs.getInt(1);
            rows.dungeon = rs.getString(2);
        }, uid);

        if (rows.dungeon == null || rows.dungeon.isBlank()) {
            throw new IllegalArgumentException("该账号没有地下城解锁记录，无数据可升级");
        }
        StringBuilder upgraded = new StringBuilder();
        for (String entry : rows.dungeon.split(",")) {
            String[] parts = entry.trim().split("\\|");
            if (parts.length != 2) {
                continue;
            }
            if (upgraded.length() > 0) {
                upgraded.append(',');
            }
            upgraded.append(parts[0]).append("|3");
        }
        if (upgraded.length() == 0) {
            throw new IllegalArgumentException("地下城记录格式无法解析");
        }
        cain.update("UPDATE member_dungeon SET dungeon = ? WHERE m_id = ?", upgraded.toString(), uid);
        logService.operateLog(conn.sourceKey(), operator, "全图地狱", "uid=" + uid, request);
        return upgraded.toString().split(",").length;
    }

    private static class List2 {
        int mid;
        String dungeon;
    }

    // ==================== 清理三件套（高危，ADR-0007） ====================

    /** target: inventory(清背包) / avatar(清时装，保留穿戴 slot<10) / creature(清宠物，保留出战 slot=238) */
    public void clear(DbConnection conn, int characNo, String target, String operator,
                      jakarta.servlet.http.HttpServletRequest request) {
        JdbcTemplate cain2nd = gameDb.taiwanCain2nd(conn);
        switch (target) {
            case "inventory" -> cain2nd.update(
                    "UPDATE inventory SET inventory = NULL WHERE charac_no = ?", characNo);
            case "avatar" -> cain2nd.update(
                    "DELETE FROM user_items WHERE charac_no = ? AND slot >= 10", characNo);
            case "creature" -> cain2nd.update(
                    "DELETE FROM creature_items WHERE charac_no = ? AND slot != 238", characNo);
            default -> throw new IllegalArgumentException("无效的清理目标: " + target);
        }
        logService.operateLog(conn.sourceKey(), operator, "清理-" + target, "charac_no=" + characNo, request);
    }

    // ==================== 删除 / 恢复角色（仅 delete_flag，ADR-0007） ====================

    public void setDeleteFlag(DbConnection conn, int characNo, boolean delete, String operator,
                              jakarta.servlet.http.HttpServletRequest request) {
        JdbcTemplate cain = gameDb.taiwanCain(conn);
        requireRole(cain, characNo);
        cain.update("UPDATE charac_info SET delete_flag = ? WHERE charac_no = ?",
                delete ? 1 : 0, characNo);
        logService.operateLog(conn.sourceKey(), operator, delete ? "删除角色" : "恢复角色",
                "charac_no=" + characNo, request);
    }

    /** 释放已删角色名：delete_flag=1 的角色名加 del_ 前缀（latin1 库内直接拼接） */
    public int releaseNames(DbConnection conn, String operator,
                            jakarta.servlet.http.HttpServletRequest request) {
        int n = gameDb.taiwanCain(conn).update(
                "UPDATE charac_info SET charac_name = CONCAT('del_', charac_name) WHERE delete_flag = 1");
        logService.operateLog(conn.sourceKey(), operator, "释放角色名", "影响行数=" + n, request);
        return n;
    }

    // ==================== 邮件软删（ADR-0007：只软删） ====================

    public int softDeleteEmail(DbConnection conn, Integer characNo, String operator,
                               jakarta.servlet.http.HttpServletRequest request) {
        JdbcTemplate cain2nd = gameDb.taiwanCain2nd(conn);
        int n;
        if (characNo != null) {
            n = cain2nd.update(
                    "UPDATE postal SET delete_flag = 1 WHERE receive_charac_no = ? AND delete_flag = 0", characNo);
        } else {
            n = cain2nd.update("UPDATE postal SET delete_flag = 1 WHERE delete_flag = 0");
        }
        logService.operateLog(conn.sourceKey(), operator, "邮件软删",
                (characNo != null ? "charac_no=" + characNo : "全服") + ", 影响行数=" + n, request);
        return n;
    }

    // ==================== 全局建角色限制 ====================

    public int resetCreateLimitGlobal(DbConnection conn, String operator,
                                      jakarta.servlet.http.HttpServletRequest request) {
        int n = gameDb.dTaiwan(conn).update("UPDATE limit_create_character SET count = 0");
        logService.operateLog(conn.sourceKey(), operator, "全局解除建角色限制", "影响行数=" + n, request);
        return n;
    }

    private void requireRole(JdbcTemplate cain, int characNo) {
        Integer exists = queryInt(cain, "SELECT charac_no FROM charac_info WHERE charac_no = ?", characNo);
        if (exists == null) {
            throw new IllegalArgumentException("角色不存在");
        }
    }

    private Integer queryInt(JdbcTemplate db, String sql, Object... args) {
        var list = db.query(sql, (rs, i) -> rs.getInt(1), args);
        return list.isEmpty() ? null : list.get(0);
    }
}
