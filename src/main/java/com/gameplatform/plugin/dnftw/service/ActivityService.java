package com.gameplatform.plugin.dnftw.service;

import com.gameplatform.plugin.dnftw.gamedb.DbConnection;
import com.gameplatform.plugin.dnftw.gamedb.GameDbManager;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 活动管理（AY.DNF.GMTool §4.7）：活动本质是向 d_taiwan.dnf_event_log 插一行，
 * event_type 对应活动号，parameter1/2 为倍数/开关参数。
 */
@Service
@RequiredArgsConstructor
public class ActivityService {

    private final GameDbManager gameDb;
    private final PluginLogService logService;

    @Data
    public static class EventInfoVO {
        private int eventId;
        private String explain;
    }

    @Data
    public static class EventLogVO {
        private long logId;
        private int eventType;
        private String parameter1;
        private String parameter2;
        private String explain;
    }

    /** 可添加的活动（dnf_event_info 中有说明且非占位行） */
    public List<EventInfoVO> addable(DbConnection conn) {
        return gameDb.dTaiwan(conn).query(
                "SELECT event_id, event_explain FROM dnf_event_info " +
                        "WHERE event_explain IS NOT NULL AND event_explain NOT LIKE 'event%' " +
                        "ORDER BY event_id",
                (rs, i) -> {
                    EventInfoVO vo = new EventInfoVO();
                    vo.setEventId(rs.getInt("event_id"));
                    vo.setExplain(rs.getString("event_explain"));
                    return vo;
                });
    }

    /** 已添加的活动（log ⋈ info） */
    public Map<String, Object> logs(DbConnection conn, int page, int size) {
        JdbcTemplate db = gameDb.dTaiwan(conn);
        Long total = db.queryForObject(
                "SELECT COUNT(*) FROM dnf_event_log l INNER JOIN dnf_event_info i ON l.event_type = i.event_id",
                Long.class);
        List<EventLogVO> records = db.query(
                "SELECT l.log_id, l.event_type, l.parameter1, l.parameter2, i.event_explain " +
                        "FROM dnf_event_log l INNER JOIN dnf_event_info i ON l.event_type = i.event_id " +
                        "ORDER BY l.log_id LIMIT ? OFFSET ?",
                (rs, i) -> {
                    EventLogVO vo = new EventLogVO();
                    vo.setLogId(rs.getLong("log_id"));
                    vo.setEventType(rs.getInt("event_type"));
                    vo.setParameter1(rs.getString("parameter1"));
                    vo.setParameter2(rs.getString("parameter2"));
                    vo.setExplain(rs.getString("event_explain"));
                    return vo;
                }, size, (page - 1) * size);
        Map<String, Object> resp = new HashMap<>();
        resp.put("records", records);
        resp.put("total", total);
        resp.put("page", page);
        resp.put("size", size);
        return resp;
    }

    /** 添加活动：向 dnf_event_log 插入一行（其余列按 C# 工具写死 0/空） */
    public void add(DbConnection conn, int eventType, String param1, String param2, String operator,
                    jakarta.servlet.http.HttpServletRequest request) {
        gameDb.dTaiwan(conn).update(
                "INSERT INTO dnf_event_log (occ_time, event_type, parameter1, parameter2, server_id, " +
                        "event_flag, start_time, end_time, m_id, expl, etc) " +
                        "VALUES (0, ?, ?, ?, 0, 0, 0, 0, 0, '0', '')",
                eventType, param1, param2);
        logService.operateLog(conn.sourceKey(), operator, "添加活动",
                "event_type=" + eventType + ", p1=" + param1 + ", p2=" + param2, request);
    }

    public void delete(DbConnection conn, long logId, String operator,
                       jakarta.servlet.http.HttpServletRequest request) {
        gameDb.dTaiwan(conn).update("DELETE FROM dnf_event_log WHERE log_id = ?", logId);
        logService.operateLog(conn.sourceKey(), operator, "删除活动", "log_id=" + logId, request);
    }
}
