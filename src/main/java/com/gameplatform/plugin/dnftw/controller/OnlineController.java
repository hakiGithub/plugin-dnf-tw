package com.gameplatform.plugin.dnftw.controller;

import com.gameplatform.common.result.Result;
import com.gameplatform.plugin.dnftw.gamedb.DbConnection;
import com.gameplatform.plugin.dnftw.service.DbConnectionResolver;
import com.gameplatform.plugin.dnftw.service.OnlineService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** 在线玩家监控 + 账号封禁 */
@Slf4j
@RestController
@RequestMapping("/api/plugin/dnf_tw")
@RequiredArgsConstructor
public class OnlineController {

    private final OnlineService onlineService;
    private final DbConnectionResolver connectionResolver;

    @GetMapping({"/instances/{instanceId}/online", "/profiles/{profileId}/online"})
    public Result<Map<String, Object>> list(@PathVariable(required = false) Long instanceId,
                                            @PathVariable(required = false) String profileId,
                                            @RequestParam(required = false) String accountName,
                                            @RequestParam(required = false) String characName,
                                            @RequestParam(defaultValue = "false") boolean onlyOnline,
                                            @RequestParam(defaultValue = "1") int page,
                                            @RequestParam(defaultValue = "20") int size) {
        DbConnection conn = connectionResolver.resolve(instanceId, profileId);
        return Result.success(onlineService.list(conn, accountName, characName, onlyOnline, page, size));
    }

    @GetMapping({"/instances/{instanceId}/accounts/{uid}/punish", "/profiles/{profileId}/accounts/{uid}/punish"})
    public Result<List<OnlineService.PunishVO>> punishList(@PathVariable(required = false) Long instanceId,
                                                           @PathVariable(required = false) String profileId,
                                                           @PathVariable int uid) {
        DbConnection conn = connectionResolver.resolve(instanceId, profileId);
        return Result.success(onlineService.punishList(conn, uid));
    }

    @PostMapping({"/instances/{instanceId}/accounts/{uid}/punish", "/profiles/{profileId}/accounts/{uid}/punish"})
    public Result<Void> punish(@PathVariable(required = false) Long instanceId,
                               @PathVariable(required = false) String profileId,
                               @PathVariable int uid, @RequestParam int days,
                               HttpServletRequest request) {
        DbConnection conn = connectionResolver.resolve(instanceId, profileId);
        onlineService.punish(conn, uid, days, operator(request), request);
        return Result.success();
    }

    @DeleteMapping({"/instances/{instanceId}/accounts/{uid}/punish", "/profiles/{profileId}/accounts/{uid}/punish"})
    public Result<Void> unpunish(@PathVariable(required = false) Long instanceId,
                                 @PathVariable(required = false) String profileId,
                                 @PathVariable int uid, HttpServletRequest request) {
        DbConnection conn = connectionResolver.resolve(instanceId, profileId);
        onlineService.unpunish(conn, uid, operator(request), request);
        return Result.success();
    }

    private String operator(HttpServletRequest request) {
        return request != null ? request.getRemoteAddr() : "unknown";
    }
}
