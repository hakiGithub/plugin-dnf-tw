package com.gameplatform.plugin.dnftw.service;

import com.gameplatform.plugin.dnftw.gamedb.DbConnection;
import com.gameplatform.plugin.dnftw.gamedb.GameDbManager;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 在线玩家监控 + 账号封禁（AY.DNF.GMTool §4.4 对照）。
 * <p>
 * 在线判定用 {@code taiwan_login.login_account_3.login_status = 1}（不借用
 * taiwan_game_event 表——那是 C# 工具对私服表复用的 hack，语义不可靠）。
 */
@Service
@RequiredArgsConstructor
public class OnlineService {

    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final GameDbManager gameDb;
    private final PluginLogService logService;

    @Data
    public static class OnlineVO {
        private int uid;
        private String accountName;
        private int characNo;
        private String characName;
        private int lev;
        private String lastPlayTime;
        private boolean online;
    }

    /** 在线/全部玩家搜索：账号名/角色名模糊过滤，仅在线开关。角色名乱码修正同 RoleService。 */
    public Map<String, Object> list(DbConnection conn, String accountName, String characName,
                                    boolean onlyOnline, int page, int size) {
        JdbcTemplate cain = gameDb.taiwanCain(conn);
        JdbcTemplate dTaiwan = gameDb.dTaiwan(conn);
        JdbcTemplate login = gameDb.taiwanLogin(conn);

        // 在线 uid 集合（m_id）
        List<Integer> onlineUids = onlyOnline
                ? login.query("SELECT m_id FROM login_account_3 WHERE login_status = 1",
                        (rs, i) -> rs.getInt(1))
                : login.query("SELECT m_id FROM login_account_3 WHERE login_status = 1", (rs, i) -> rs.getInt(1));
        String onlineIn = "(" + String.join(",", onlineUids.stream().map(String::valueOf).toList()) + ")";
        boolean filterOnline = !onlineUids.isEmpty();

        StringBuilder accWhere = new StringBuilder(" WHERE 1=1");
        List<Object> accArgs = new ArrayList<>();
        if (accountName != null && !accountName.isBlank()) {
            accWhere.append(" AND accountname LIKE ?");
            accArgs.add("%" + accountName + "%");
        }
        if (filterOnline) {
            accWhere.append(" AND UID IN ").append(onlineIn);
        }
        List<int[]> uidName = dTaiwan.query(
                "SELECT UID FROM accounts" + accWhere + " ORDER BY UID LIMIT 2000",
                (rs, i) -> new int[]{rs.getInt(1)}, accArgs.toArray());
        if (uidName.isEmpty()) {
            return empty(page, size);
        }
        String uidIn = "(" + String.join(",",
                uidName.stream().map(u -> String.valueOf(u[0])).toList()) + ")";

        StringBuilder roleWhere = new StringBuilder(" WHERE delete_flag = 0 AND m_id IN ").append(uidIn);
        if (characName != null && !characName.isBlank()) {
            roleWhere.append(" AND charac_name LIKE ?");
        }
        String sql = "SELECT m_id, charac_no, " +
                "CONVERT(BINARY(CONVERT(charac_name USING latin1)) USING utf8) AS charac_name, lev " +
                "FROM charac_info" + roleWhere + " ORDER BY m_id LIMIT ? OFFSET ?";
        List<Object> args = new ArrayList<>();
        if (characName != null && !characName.isBlank()) {
            args.add("%" + characName + "%");
        }
        args.add(size);
        args.add((page - 1) * size);

        List<OnlineVO> records = cain.query(sql, (rs, i) -> {
            OnlineVO vo = new OnlineVO();
            vo.setUid(rs.getInt("m_id"));
            vo.setCharacNo(rs.getInt("charac_no"));
            vo.setCharacName(rs.getString("charac_name"));
            vo.setLev(rs.getInt("lev"));
            return vo;
        }, args.toArray());

        var onlineSet = new java.util.HashSet<>(onlineUids);
        for (OnlineVO vo : records) {
            vo.setAccountName(accountName(conn, vo.getUid()));
            vo.setOnline(onlineSet.contains(vo.getUid()));
            List<String> t = cain.query(
                    "SELECT last_play_time FROM charac_stat WHERE charac_no = ?",
                    (rs, i) -> String.valueOf(rs.getTimestamp(1)), vo.getCharacNo());
            vo.setLastPlayTime(t.isEmpty() ? null : t.get(0));
        }

        Map<String, Object> resp = new HashMap<>();
        resp.put("records", records);
        resp.put("total", records.size());
        resp.put("page", page);
        resp.put("size", size);
        return resp;
    }

    // ==================== 封禁（member_punish_info） ====================

    @Data
    public static class PunishVO {
        private int mId;
        private int punishType;
        private long punishValue;
        private int applyFlag;
        private String startTime;
        private String endTime;
    }

    public List<PunishVO> punishList(DbConnection conn, int uid) {
        return gameDb.dTaiwan(conn).query(
                "SELECT m_id, punish_type, punish_value, apply_flag, start_time, end_time " +
                        "FROM member_punish_info WHERE m_id = ?",
                (rs, i) -> {
                    PunishVO vo = new PunishVO();
                    vo.setMId(rs.getInt("m_id"));
                    vo.setPunishType(rs.getInt("punish_type"));
                    vo.setPunishValue(rs.getLong("punish_value"));
                    vo.setApplyFlag(rs.getInt("apply_flag"));
                    vo.setStartTime(String.valueOf(rs.getTimestamp("start_time")));
                    vo.setEndTime(String.valueOf(rs.getTimestamp("end_time")));
                    return vo;
                }, uid);
    }

    /**
     * 封禁账号：写入 member_punish_info 一行（punish_type=1 封停，apply_flag=1 生效，
     * end_time = now + days）。列语义依私服版本，见术语表 ⚠️。
     */
    public void punish(DbConnection conn, int uid, int days, String operator,
                       jakarta.servlet.http.HttpServletRequest request) {
        String now = LocalDateTime.now().format(TS);
        String end = LocalDateTime.now().plusDays(days).format(TS);
        gameDb.dTaiwan(conn).update(
                "INSERT INTO member_punish_info (m_id, punish_type, punish_value, apply_flag, start_time, end_time) " +
                        "VALUES (?, 1, 0, 1, ?, ?)", uid, now, end);
        logService.operateLog(conn.sourceKey(), operator, "封禁账号",
                "uid=" + uid + ", " + days + " 天", request);
    }

    /** 解封：删除该账号全部封禁记录 */
    public int unpunish(DbConnection conn, int uid, String operator,
                        jakarta.servlet.http.HttpServletRequest request) {
        int n = gameDb.dTaiwan(conn).update("DELETE FROM member_punish_info WHERE m_id = ?", uid);
        logService.operateLog(conn.sourceKey(), operator, "解封账号", "uid=" + uid + ", 影响行数=" + n, request);
        return n;
    }

    private String accountName(DbConnection conn, int uid) {
        List<String> names = gameDb.dTaiwan(conn).query(
                "SELECT accountname FROM accounts WHERE UID = ?", (rs, i) -> rs.getString(1), uid);
        return names.isEmpty() ? String.valueOf(uid) : names.get(0);
    }

    private Map<String, Object> empty(int page, int size) {
        Map<String, Object> resp = new HashMap<>();
        resp.put("records", List.of());
        resp.put("total", 0);
        resp.put("page", page);
        resp.put("size", size);
        return resp;
    }
}
