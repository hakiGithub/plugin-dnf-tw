package com.gameplatform.plugin.dnftw.controller;

import com.gameplatform.common.result.Result;
import com.gameplatform.plugin.dnftw.auction.AuctionConfigSpec;
import com.gameplatform.plugin.dnftw.auction.AuctionService;
import com.gameplatform.plugin.dnftw.gamedb.DbConnection;
import com.gameplatform.plugin.dnftw.service.DbConnectionResolver;
import com.gameplatform.plugin.schedule.ScheduleCreateRequest;
import com.gameplatform.plugin.schedule.ScheduleQuery;
import com.gameplatform.plugin.schedule.ScheduleService;
import com.gameplatform.plugin.schedule.ScheduleVO;
import com.gameplatform.plugin.task.TaskService;
import com.gameplatform.plugin.task.TaskSubmitRequest;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 拍卖行管理（ADR-0010）：仅实例源——所有路由只挂 /instances。
 */
@Slf4j
@RestController
@RequestMapping("/api/plugin/dnf_tw/instances/{instanceId}/auction")
@RequiredArgsConstructor
public class AuctionController {

    private final AuctionService auctionService;
    private final DbConnectionResolver connectionResolver;
    private final TaskService taskService;
    private final ScheduleService scheduleService;

    @GetMapping("/state")
    public Result<Map<String, Object>> state(@PathVariable Long instanceId) {
        DbConnection conn = connectionResolver.resolve(instanceId, null);
        return Result.success(auctionService.state(conn, instanceId));
    }

    @GetMapping("/config")
    public Result<AuctionConfigSpec> config(@PathVariable Long instanceId) {
        return Result.success(auctionService.config(instanceId));
    }

    @PutMapping("/config")
    public Result<Void> saveConfig(@PathVariable Long instanceId, @RequestBody AuctionConfigSpec spec,
                                   HttpServletRequest request) {
        auctionService.saveConfig(instanceId, spec, operator(request), request);
        return Result.success();
    }

    @GetMapping("/whitelist")
    public Result<List<AuctionService.WhitelistItem>> whitelist(@PathVariable Long instanceId) {
        DbConnection conn = connectionResolver.resolve(instanceId, null);
        return Result.success(auctionService.whitelist(conn));
    }

    /** 白名单分页（keyword 按 cname/item_id 过滤） */
    @GetMapping("/whitelist/page")
    public Result<Map<String, Object>> whitelistPage(@PathVariable Long instanceId,
                                                     @RequestParam(required = false) String keyword,
                                                     @RequestParam(defaultValue = "1") int page,
                                                     @RequestParam(defaultValue = "20") int size) {
        DbConnection conn = connectionResolver.resolve(instanceId, null);
        return Result.success(auctionService.whitelistPage(conn, keyword,
                Math.max(1, page), Math.min(Math.max(1, size), 100)));
    }

    @PostMapping("/whitelist")
    public Result<Void> saveWhitelist(@PathVariable Long instanceId,
                                      @RequestBody AuctionService.WhitelistItem item,
                                      HttpServletRequest request) {
        DbConnection conn = connectionResolver.resolve(instanceId, null);
        auctionService.saveWhitelist(conn, item, operator(request), request);
        return Result.success();
    }

    @DeleteMapping("/whitelist/{itemId}")
    public Result<Void> deleteWhitelist(@PathVariable Long instanceId, @PathVariable int itemId,
                                        HttpServletRequest request) {
        DbConnection conn = connectionResolver.resolve(instanceId, null);
        auctionService.deleteWhitelist(conn, itemId, operator(request), request);
        return Result.success();
    }

    /** 手动执行一次（任务中心异步，进度/日志见任务详情） */
    @PostMapping("/run")
    public Result<Map<String, Object>> run(@PathVariable Long instanceId) {
        String taskId = taskService.submit(TaskSubmitRequest.builder()
                .taskType("auctionRun")
                .scopeType("INSTANCE")
                .scopeKey(String.valueOf(instanceId))
                .payload(Map.of("instanceId", instanceId))
                .build());
        return Result.success(Map.of("taskId", taskId));
    }

    /** 创建定时计划（intervalMinutes → cron） */
    @PostMapping("/schedule")
    public Result<Map<String, Object>> createSchedule(@PathVariable Long instanceId,
                                                      @RequestParam int intervalMinutes) {
        if (intervalMinutes < 10 || intervalMinutes > 1440) {
            return Result.fail("间隔分钟必须在 [10, 1440]（拍卖行执行有开销，不建议过于频繁）");
        }
        String cron = intervalMinutes == 1 ? "0 * * * * ?" : "0 */" + intervalMinutes + " * * * ?";
        String id = scheduleService.create(ScheduleCreateRequest.builder()
                .name("拍卖行：实例" + instanceId + " 每" + intervalMinutes + "分钟")
                .handlerKey("auctionRun")
                .cron(cron)
                .payload(Map.of("instanceId", instanceId))
                .enabled(Boolean.TRUE)
                .build());
        return Result.success(Map.of("id", id));
    }

    @GetMapping("/schedule")
    public Result<Map<String, Object>> listSchedules(@PathVariable Long instanceId) {
        var page = scheduleService.list(ScheduleQuery.builder()
                .handlerKey("auctionRun").page(1).size(50).build());
        Map<String, Object> resp = new HashMap<>();
        resp.put("records", page.getRecords() != null ? page.getRecords() : List.of());
        resp.put("total", page.getTotal());
        return Result.success(resp);
    }

    private String operator(HttpServletRequest request) {
        return request != null ? request.getRemoteAddr() : "unknown";
    }
}
