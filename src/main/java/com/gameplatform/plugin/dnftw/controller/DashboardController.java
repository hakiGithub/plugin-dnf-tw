package com.gameplatform.plugin.dnftw.controller;

import com.gameplatform.common.result.Result;
import com.gameplatform.plugin.dnftw.gamedb.DbConnection;
import com.gameplatform.plugin.dnftw.gamedb.GameDbManager;
import com.gameplatform.plugin.dnftw.service.DashboardService;
import com.gameplatform.plugin.dnftw.service.DbConnectionResolver;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 仪表盘。聚合总览（/dashboard/overview）跨全部连接源；明细统计走多实例路由（ADR-0003）：
 * /instances/{instanceId}/... 与 /profiles/{profileId}/... 同构。
 * <p>
 * 注册约定（PluginSpringContextFactory）：类级路径经 stripApiPrefix 去 /api 后作 basePath，
 * 方法级路径原样拼接——故双源路由必须放方法级相对路径，不能写完整 /api 路径。
 */
@Slf4j
@RestController
@RequestMapping("/api/plugin/dnf_tw")
@RequiredArgsConstructor
public class DashboardController {

    private final DashboardService dashboardService;
    private final DbConnectionResolver connectionResolver;
    private final GameDbManager gameDb;

    /** 多实例聚合总览：全部 dnf_tw 实例（接管感知）+ 未关联实例的档案 */
    @GetMapping("/dashboard/overview")
    public Result<List<DashboardService.OverviewItem>> overview() {
        return Result.success(dashboardService.aggregate());
    }

    @GetMapping({"/instances/{instanceId}/dashboard/stat/count",
            "/profiles/{profileId}/dashboard/stat/count"})
    public Result<DashboardService.StatCount> statCount(@PathVariable(required = false) Long instanceId,
                                                        @PathVariable(required = false) String profileId) {
        DbConnection conn = connectionResolver.resolve(instanceId, profileId);
        return Result.success(dashboardService.statCount(conn));
    }

    @GetMapping({"/instances/{instanceId}/dashboard/stat/top5",
            "/profiles/{profileId}/dashboard/stat/top5"})
    public Result<Map<String, Object>> top5(@PathVariable(required = false) Long instanceId,
                                            @PathVariable(required = false) String profileId) {
        DbConnection conn = connectionResolver.resolve(instanceId, profileId);
        return Result.success(dashboardService.top5(conn));
    }

    @GetMapping({"/instances/{instanceId}/dashboard/stat/chart",
            "/profiles/{profileId}/dashboard/stat/chart"})
    public Result<DashboardService.Chart> chart(@PathVariable(required = false) Long instanceId,
                                                @PathVariable(required = false) String profileId) {
        DbConnection conn = connectionResolver.resolve(instanceId, profileId);
        return Result.success(dashboardService.chart(conn));
    }

    @GetMapping({"/instances/{instanceId}/dashboard/health",
            "/profiles/{profileId}/dashboard/health"})
    public Result<Map<String, Object>> health(@PathVariable(required = false) Long instanceId,
                                              @PathVariable(required = false) String profileId) {
        DbConnection conn = connectionResolver.resolve(instanceId, profileId);
        boolean ok = gameDb.healthCheck(conn);
        if (!ok) {
            // 失败强制重建一次再测（隧道断开自愈路径）
            gameDb.rebuild(conn);
            ok = gameDb.healthCheck(conn);
        }
        return Result.success(Map.of("gameDbConnected", ok));
    }
}
