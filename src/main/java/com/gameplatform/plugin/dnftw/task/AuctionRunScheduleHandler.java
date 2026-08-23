package com.gameplatform.plugin.dnftw.task;

import com.gameplatform.plugin.dnftw.auction.AuctionService;
import com.gameplatform.plugin.schedule.ScheduledTaskHandler;
import com.gameplatform.plugin.task.TaskContext;
import com.gameplatform.plugin.task.TaskPayload;
import com.gameplatform.plugin.task.TaskResult;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 拍卖行定时执行（ADR-0010，同 ADR-0008 模式）：payload {instanceId}。
 */
@Component
@RequiredArgsConstructor
public class AuctionRunScheduleHandler implements ScheduledTaskHandler {

    private final AuctionService auctionService;

    @Override
    public String getKey() {
        return "auctionRun";
    }

    @Override
    public String getDisplayName() {
        return "拍卖行定时扫货/补货";
    }

    @Override
    public long getDefaultTimeoutMs() {
        return 10 * 60 * 1000L;
    }

    @Override
    public TaskResult execute(TaskContext ctx, TaskPayload payload) throws Exception {
        Long instanceId = payload.getLong("instanceId");
        if (instanceId == null) {
            return TaskResult.failure("payload 缺少 instanceId（拍卖行仅实例源）");
        }
        AuctionService.RunReport report = auctionService.runOnce(instanceId, ctx::log);
        return TaskResult.success(java.util.Map.of(
                "bought", report.bought(),
                "restocked", report.restocked(),
                "renewed", report.renewed()));
    }
}
