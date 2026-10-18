package com.gameplatform.plugin.dnftw.controller;

import com.gameplatform.common.result.Result;
import com.gameplatform.plugin.dnftw.gamedb.GameDatabases;
import com.gameplatform.plugin.dnftw.service.ActivityService;
import com.gameplatform.plugin.dnftw.gamedb.ConnectionSources;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** 活动管理（dnf_event_info / dnf_event_log） */
@Slf4j
@RestController
@RequestMapping("/api/plugin/dnf_tw")
@RequiredArgsConstructor
public class ActivityController {

    private final ActivityService activityService;
    private final ConnectionSources connectionSources;

    @GetMapping({"/instances/{instanceId}/activities", "/profiles/{profileId}/activities"})
    public Result<List<ActivityService.EventInfoVO>> addable(@PathVariable(required = false) Long instanceId,
                                                             @PathVariable(required = false) String profileId) {
        GameDatabases db = connectionSources.open(instanceId, profileId);
        return Result.success(activityService.addable(db));
    }

    @GetMapping({"/instances/{instanceId}/activities/logs", "/profiles/{profileId}/activities/logs"})
    public Result<Map<String, Object>> logs(@PathVariable(required = false) Long instanceId,
                                            @PathVariable(required = false) String profileId,
                                            @RequestParam(defaultValue = "1") int page,
                                            @RequestParam(defaultValue = "20") int size) {
        GameDatabases db = connectionSources.open(instanceId, profileId);
        return Result.success(activityService.logs(db, page, size));
    }

    @PostMapping({"/instances/{instanceId}/activities", "/profiles/{profileId}/activities"})
    public Result<Void> add(@PathVariable(required = false) Long instanceId,
                            @PathVariable(required = false) String profileId,
                            @Valid @RequestBody AddActivityDTO dto, HttpServletRequest request) {
        GameDatabases db = connectionSources.open(instanceId, profileId);
        activityService.add(db, dto.getEventType(), dto.getParameter1(), dto.getParameter2(),
                operator(request), request);
        return Result.success();
    }

    @DeleteMapping({"/instances/{instanceId}/activities/{logId}", "/profiles/{profileId}/activities/{logId}"})
    public Result<Void> delete(@PathVariable(required = false) Long instanceId,
                               @PathVariable(required = false) String profileId,
                               @PathVariable long logId, HttpServletRequest request) {
        GameDatabases db = connectionSources.open(instanceId, profileId);
        activityService.delete(db, logId, operator(request), request);
        return Result.success();
    }

    private String operator(HttpServletRequest request) {
        return request != null ? request.getRemoteAddr() : "unknown";
    }

    @Data
    public static class AddActivityDTO {
        @NotNull
        private Integer eventType;
        private String parameter1;
        private String parameter2;
    }
}
