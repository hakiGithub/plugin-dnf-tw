package com.gameplatform.plugin.dnftw.controller;

import com.gameplatform.common.result.Result;
import com.gameplatform.plugin.dnftw.gamedb.DbConnection;
import com.gameplatform.plugin.dnftw.service.DbConnectionResolver;
import com.gameplatform.plugin.dnftw.service.GmToolService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * 超管工具（AY.DNF.GMTool 移植）：资源充值/属性工具箱/转职/全图地狱/清理/删恢复角色/释放名/邮件软删。
 * 高危操作防护见 ADR-0007。
 */
@Slf4j
@RestController
@RequestMapping("/api/plugin/dnf_tw")
@RequiredArgsConstructor
public class GmToolController {

    private final GmToolService gmToolService;
    private final DbConnectionResolver connectionResolver;

    /** 角色资源充值（增量）。type: gold|sp|tp|qp|win|pvp_point */
    @PostMapping({"/instances/{instanceId}/gm/roles/{characNo}/grant",
            "/profiles/{profileId}/gm/roles/{characNo}/grant"})
    public Result<Void> grant(@PathVariable(required = false) Long instanceId,
                              @PathVariable(required = false) String profileId,
                              @PathVariable int characNo, @Valid @RequestBody GrantDTO dto,
                              HttpServletRequest request) {
        DbConnection conn = connectionResolver.resolve(instanceId, profileId);
        gmToolService.grant(conn, characNo, dto.getType(), dto.getAmount(), operator(request), request);
        return Result.success();
    }

    /** 属性工具箱。item: slot|weight|expert|equip_level */
    @PostMapping({"/instances/{instanceId}/gm/roles/{characNo}/boost",
            "/profiles/{profileId}/gm/roles/{characNo}/boost"})
    public Result<Void> boost(@PathVariable(required = false) Long instanceId,
                              @PathVariable(required = false) String profileId,
                              @PathVariable int characNo, @Valid @RequestBody BoostDTO dto,
                              HttpServletRequest request) {
        DbConnection conn = connectionResolver.resolve(instanceId, profileId);
        gmToolService.boost(conn, characNo, dto.getItem(), operator(request), request);
        return Result.success();
    }

    /** 转职/觉醒（lev<50 强制未觉醒） */
    @PostMapping({"/instances/{instanceId}/gm/roles/{characNo}/job",
            "/profiles/{profileId}/gm/roles/{characNo}/job"})
    public Result<Void> changeJob(@PathVariable(required = false) Long instanceId,
                                  @PathVariable(required = false) String profileId,
                                  @PathVariable int characNo, @Valid @RequestBody JobDTO dto,
                                  HttpServletRequest request) {
        DbConnection conn = connectionResolver.resolve(instanceId, profileId);
        gmToolService.changeJob(conn, characNo, dto.getJob(), dto.getGrowType(), operator(request), request);
        return Result.success();
    }

    /** 全图地狱：将该账号现有解锁难度全部升为 3 */
    @PostMapping({"/instances/{instanceId}/gm/accounts/{uid}/hell",
            "/profiles/{profileId}/gm/accounts/{uid}/hell"})
    public Result<Map<String, Object>> hell(@PathVariable(required = false) Long instanceId,
                                            @PathVariable(required = false) String profileId,
                                            @PathVariable int uid, HttpServletRequest request) {
        DbConnection conn = connectionResolver.resolve(instanceId, profileId);
        int n = gmToolService.hellDungeon(conn, uid, operator(request), request);
        return Result.success(Map.of("upgraded", n));
    }

    /** 清理三件套（高危）。target: inventory|avatar|creature */
    @PostMapping({"/instances/{instanceId}/gm/roles/{characNo}/clear",
            "/profiles/{profileId}/gm/roles/{characNo}/clear"})
    public Result<Void> clear(@PathVariable(required = false) Long instanceId,
                              @PathVariable(required = false) String profileId,
                              @PathVariable int characNo, @Valid @RequestBody ClearDTO dto,
                              HttpServletRequest request) {
        DbConnection conn = connectionResolver.resolve(instanceId, profileId);
        gmToolService.clear(conn, characNo, dto.getTarget(), operator(request), request);
        return Result.success();
    }

    /** 删除/恢复角色（仅 delete_flag，ADR-0007） */
    @PostMapping({"/instances/{instanceId}/gm/roles/{characNo}/delete_flag",
            "/profiles/{profileId}/gm/roles/{characNo}/delete_flag"})
    public Result<Void> setDeleteFlag(@PathVariable(required = false) Long instanceId,
                                      @PathVariable(required = false) String profileId,
                                      @PathVariable int characNo, @RequestParam boolean delete,
                                      HttpServletRequest request) {
        DbConnection conn = connectionResolver.resolve(instanceId, profileId);
        gmToolService.setDeleteFlag(conn, characNo, delete, operator(request), request);
        return Result.success();
    }

    /** 释放已删角色名（全局） */
    @PostMapping({"/instances/{instanceId}/gm/release_names", "/profiles/{profileId}/gm/release_names"})
    public Result<Map<String, Object>> releaseNames(@PathVariable(required = false) Long instanceId,
                                                    @PathVariable(required = false) String profileId,
                                                    HttpServletRequest request) {
        DbConnection conn = connectionResolver.resolve(instanceId, profileId);
        return Result.success(Map.of("affected", gmToolService.releaseNames(conn, operator(request), request)));
    }

    /** 全局解除建角色限制 */
    @PostMapping({"/instances/{instanceId}/gm/reset_create_limit",
            "/profiles/{profileId}/gm/reset_create_limit"})
    public Result<Map<String, Object>> resetCreateLimit(@PathVariable(required = false) Long instanceId,
                                                        @PathVariable(required = false) String profileId,
                                                        HttpServletRequest request) {
        DbConnection conn = connectionResolver.resolve(instanceId, profileId);
        return Result.success(Map.of("affected",
                gmToolService.resetCreateLimitGlobal(conn, operator(request), request)));
    }

    /** 邮件软删：带 characNo 删该角色，不带则全服（软删，ADR-0007） */
    @PostMapping({"/instances/{instanceId}/gm/emails/soft_delete",
            "/profiles/{profileId}/gm/emails/soft_delete"})
    public Result<Map<String, Object>> softDeleteEmail(@PathVariable(required = false) Long instanceId,
                                                       @PathVariable(required = false) String profileId,
                                                       @RequestParam(required = false) Integer characNo,
                                                       HttpServletRequest request) {
        DbConnection conn = connectionResolver.resolve(instanceId, profileId);
        return Result.success(Map.of("affected",
                gmToolService.softDeleteEmail(conn, characNo, operator(request), request)));
    }

    private String operator(HttpServletRequest request) {
        return request != null ? request.getRemoteAddr() : "unknown";
    }

    @Data
    public static class GrantDTO {
        @NotNull
        private String type;
        @NotNull
        private Integer amount;
    }

    @Data
    public static class BoostDTO {
        @NotNull
        private String item;
    }

    @Data
    public static class JobDTO {
        @NotNull
        private Integer job;
        @NotNull
        private Integer growType;
    }

    @Data
    public static class ClearDTO {
        @NotNull
        private String target;
    }
}
