package com.gameplatform.plugin.dnftw.schedule;

import com.gameplatform.plugin.dnftw.gamedb.DbConnection;
import com.gameplatform.plugin.dnftw.service.DbConnectionResolver;
import com.gameplatform.plugin.schedule.ScheduledTaskHandler;
import com.gameplatform.plugin.task.TaskContext;
import com.gameplatform.plugin.task.TaskPayload;
import com.gameplatform.plugin.task.TaskResult;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 泡点发放处理器（ADR-0008）：按 payload 给全体账号增量发放 D币/D点。
 * <p>
 * payload：{@code sourceKey 不适用——必须携带 instanceId 或 profileId}（多实例模型下
 * 泡点计划绑定具体一套游戏库），以及 {@code type: cera|cera_point}、{@code amount}。
 * 修正 C# 源工具两个陷阱：方法名反置不复刻；D点日志误用变量不复刻。
 */
@Component
@RequiredArgsConstructor
public class BubbleGrantScheduleHandler implements ScheduledTaskHandler {

    private final DbConnectionResolver connectionResolver;

    @Override
    public String getKey() {
        return "bubbleGrant";
    }

    @Override
    public String getDisplayName() {
        return "泡点发放（全体账号加 D币/D点）";
    }

    @Override
    public long getDefaultTimeoutMs() {
        return 5 * 60 * 1000L;
    }

    @Override
    public TaskResult execute(TaskContext ctx, TaskPayload payload) throws Exception {
        Long instanceId = payload.getLong("instanceId");
        String profileId = payload.getString("profileId", null);
        if (instanceId == null && (profileId == null || profileId.isBlank())) {
            return TaskResult.failure("payload 缺少 instanceId 或 profileId（泡点计划必须绑定具体游戏库）");
        }
        String type = payload.getString("type", "cera");
        int amount = payload.getInteger("amount", 0);
        if (amount <= 0 || amount > 1_000_000) {
            return TaskResult.failure("amount 必须在 (0, 1000000] 区间");
        }
        if (!"cera".equals(type) && !"cera_point".equals(type)) {
            return TaskResult.failure("type 仅支持 cera | cera_point");
        }

        DbConnection conn = connectionResolver.resolve(instanceId, profileId);
        ctx.log("泡点发放开始：连接源[" + displayNameOf(conn) + "] (" + conn.sourceKey()
                + "), " + typeName(type) + " +" + amount);

        String sql = "cera".equals(type)
                ? "UPDATE cash_cera SET cera = cera + " + amount
                : "UPDATE cash_cera_point SET cera_point = cera_point + " + amount;
        int rows = gameDb.taiwanBilling(conn).update(sql);

        ctx.log("发放完成：连接源[" + displayNameOf(conn) + "]，影响账号数=" + rows);
        ctx.reportProgress(100, "发放完成");
        return TaskResult.success(java.util.Map.of(
                "sourceKey", conn.sourceKey(),
                "sourceName", displayNameOf(conn),
                "type", type,
                "amount", amount,
                "affectedRows", rows));
    }

    private final com.gameplatform.plugin.dnftw.gamedb.GameDbManager gameDb;

    /** sourceKey → 展示名：实例名 / 档案名；失败退回 sourceKey */
    private String displayNameOf(DbConnection conn) {
        try {
            if (conn.sourceKey().startsWith("instance:")) {
                Long id = Long.valueOf(conn.sourceKey().substring("instance:".length()));
                var inst = instanceQueryService.getInstanceById(id);
                return inst != null && inst.getInstanceName() != null ? inst.getInstanceName() : conn.sourceKey();
            }
            if (conn.sourceKey().startsWith("profile:")) {
                String id = conn.sourceKey().substring("profile:".length());
                var profile = profileService.get(id);
                return profile != null && profile.getName() != null ? profile.getName() : conn.sourceKey();
            }
        } catch (Exception ignore) {
            // 名称解析失败不影响发放
        }
        return conn.sourceKey();
    }

    private String typeName(String type) {
        return "cera".equals(type) ? "D币" : "D点";
    }

    private final com.gameplatform.plugin.service.InstanceQueryService instanceQueryService;
    private final com.gameplatform.plugin.dnftw.service.DbProfileService profileService;
}
