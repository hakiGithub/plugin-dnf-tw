package com.gameplatform.plugin.dnftw.task;

import com.gameplatform.plugin.dnftw.auction.AuctionService;
import com.gameplatform.plugin.task.TaskContext;
import com.gameplatform.plugin.task.TaskHandler;
import com.gameplatform.plugin.task.TaskPayload;
import com.gameplatform.plugin.task.TaskResult;
import com.gameplatform.plugin.task.TaskSubmitContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 拍卖行手动执行任务（ADR-0010）：停 → 扫货 → 补货/续期 → 启。
 * payload：{instanceId}（拍卖行仅实例源）。
 */
@Component
@RequiredArgsConstructor
public class AuctionRunTaskHandler implements TaskHandler {

    private final AuctionService auctionService;

    @Override
    public String getType() {
        return "auctionRun";
    }

    @Override
    public String getDisplayName() {
        return "拍卖行扫货/补货";
    }

    @Override
    public boolean isRetryable() {
        return false; // 停/启有副作用，失败人工排查后重跑
    }

    @Override
    public int getMaxRetryCount() {
        return 0;
    }

    @Override
    public long getDefaultTimeoutMs() {
        return 10 * 60 * 1000L;
    }

    @Override
    public void onSubmit(TaskSubmitContext ctx) {
        Long instanceId = ctx.getPayload().getLong("instanceId");
        if (instanceId == null) {
            throw new IllegalArgumentException("拍卖行仅支持实例源（payload 需带 instanceId）");
        }
    }

    @Override
    public TaskResult execute(TaskContext ctx, TaskPayload payload) throws Exception {
        Long instanceId = payload.getLong("instanceId");
        AuctionService.RunReport report = auctionService.runOnce(instanceId,
                msg -> ctx.log(msg));
        ctx.reportProgress(100, "完成：扫货 " + report.bought() + " 件，补货 " + report.restocked() + " 条，续期 " + report.renewed() + " 条");
        return TaskResult.success(Map.of(
                "bought", report.bought(),
                "restocked", report.restocked(),
                "renewed", report.renewed()));
    }

    @Override
    public String getResultSummary(TaskResult result) {
        if (result.isSuccess()) {
            return "扫货 " + result.getData().get("bought") + " 件，补货 " + result.getData().get("restocked")
                    + " 条，续期 " + result.getData().get("renewed") + " 条";
        }
        return result.getMessage();
    }
}
