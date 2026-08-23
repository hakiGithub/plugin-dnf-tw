package com.gameplatform.plugin.dnftw.controller;

import com.gameplatform.common.result.PageResult;
import com.gameplatform.common.result.Result;
import com.gameplatform.plugin.dnftw.service.DbConnectionResolver;
import com.gameplatform.plugin.dnftw.gamedb.DbConnection;
import com.gameplatform.plugin.schedule.ScheduleCreateRequest;
import com.gameplatform.plugin.schedule.ScheduleQuery;
import com.gameplatform.plugin.schedule.ScheduleService;
import com.gameplatform.plugin.schedule.ScheduleVO;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;

/**
 * 泡点发放计划管理（ADR-0008）：通过平台 ScheduleService 创建/启停/触发 bubbleGrant 计划。
 * 计划的统一查看/历史在平台"任务中心 → 定时计划"，此处提供插件内入口。
 */
@Slf4j
@RestController
@RequestMapping("/api/plugin/dnf_tw")
@RequiredArgsConstructor
public class ScheduleController {

    private final ScheduleService scheduleService;
    private final DbConnectionResolver connectionResolver;

    /** 创建泡点计划：间隔分钟 → cron，绑定当前连接源（instanceId/profileId 进 payload） */
    @PostMapping({"/instances/{instanceId}/schedule/bubble", "/profiles/{profileId}/schedule/bubble"})
    public Result<Map<String, Object>> createBubble(@PathVariable(required = false) Long instanceId,
                                                    @PathVariable(required = false) String profileId,
                                                    @Valid @RequestBody BubbleDTO dto) {
        if (dto.getAmount() <= 0 || dto.getAmount() > 1_000_000) {
            return Result.fail("amount 必须在 (0, 1000000] 区间");
        }
        if (dto.getIntervalMinutes() < 1 || dto.getIntervalMinutes() > 1440) {
            return Result.fail("间隔分钟必须在 [1, 1440]");
        }
        // 先验证连接源可解析，防止创建出必然失败的计划
        DbConnection conn = connectionResolver.resolve(instanceId, profileId);

        Map<String, Object> payload = new HashMap<>();
        payload.put("type", dto.getType());
        payload.put("amount", dto.getAmount());
        if (instanceId != null) {
            payload.put("instanceId", instanceId);
        } else {
            payload.put("profileId", profileId);
        }

        String cron = dto.getIntervalMinutes() == 1
                ? "0 * * * * ?"
                : "0 */" + dto.getIntervalMinutes() + " * * * ?";
        String id = scheduleService.create(ScheduleCreateRequest.builder()
                .name("泡点：" + (instanceId != null ? "实例" + instanceId : "档案" + profileId)
                        + " 每" + dto.getIntervalMinutes() + "分钟 " + dto.getType() + "+" + dto.getAmount())
                .handlerKey("bubbleGrant")
                .cron(cron)
                .payload(payload)
                .enabled(Boolean.TRUE)
                .build());
        Map<String, Object> resp = new HashMap<>();
        resp.put("id", id);
        resp.put("sourceKey", conn.sourceKey());
        return Result.success(resp);
    }

    /** 本插件（source=DNF_TW）的泡点计划列表 */
    @GetMapping("/schedule/bubble")
    public Result<PageResult<ScheduleVO>> listBubble(@RequestParam(defaultValue = "1") int page,
                                                     @RequestParam(defaultValue = "50") int size) {
        return Result.success(scheduleService.list(ScheduleQuery.builder()
                .handlerKey("bubbleGrant")
                .page(page)
                .size(size)
                .build()));
    }

    @PostMapping("/schedule/bubble/{id}/enable")
    public Result<Void> enable(@PathVariable String id) {
        scheduleService.enable(id);
        return Result.success();
    }

    @PostMapping("/schedule/bubble/{id}/disable")
    public Result<Void> disable(@PathVariable String id) {
        scheduleService.disable(id);
        return Result.success();
    }

    @DeleteMapping("/schedule/bubble/{id}")
    public Result<Void> delete(@PathVariable String id) {
        scheduleService.delete(id);
        return Result.success();
    }

    @PostMapping("/schedule/bubble/{id}/trigger")
    public Result<Map<String, Object>> trigger(@PathVariable String id) {
        return Result.success(Map.of("runId", scheduleService.trigger(id)));
    }

    @Data
    public static class BubbleDTO {
        @NotNull
        private String type;             // cera | cera_point
        @NotNull
        private Integer amount;
        @NotNull
        private Integer intervalMinutes;
    }
}
