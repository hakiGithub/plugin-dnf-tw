package com.gameplatform.plugin.dnftw.controller;

import com.gameplatform.common.result.Result;
import com.gameplatform.plugin.dnftw.gamedb.DbConnection;
import com.gameplatform.plugin.dnftw.service.DbConnectionResolver;
import com.gameplatform.plugin.dnftw.service.RoleService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 角色管理 + GM 邮件 + 任务重置。id 均为 charac_no。
 * 多实例路由（ADR-0003）：/instances/{instanceId}/... 与 /profiles/{profileId}/... 同构。
 * 注册约定（PluginSpringContextFactory）：类级只取 value()[0] 且仅对类级去 /api 前缀，
 * 故双源路由必须放方法级相对路径。
 */
@Slf4j
@RestController
@RequestMapping("/api/plugin/dnf_tw")
@RequiredArgsConstructor
public class RoleController {

    private final RoleService roleService;
    private final com.gameplatform.plugin.dnftw.service.QuestItemService questItemService;
    private final DbConnectionResolver connectionResolver;

    /** 按角色名模糊搜索（跨账号，分页）。路径与 /roles/{characNo} 不冲突（无尾段） */
    @GetMapping({"/instances/{instanceId}/roles", "/profiles/{profileId}/roles"})
    public Result<Map<String, Object>> search(@PathVariable(required = false) Long instanceId,
                                              @PathVariable(required = false) String profileId,
                                              @RequestParam String name,
                                              @RequestParam(defaultValue = "1") int page,
                                              @RequestParam(defaultValue = "20") int size) {
        DbConnection conn = connectionResolver.resolve(instanceId, profileId);
        return Result.success(roleService.searchRoles(conn, name.trim(), page, size));
    }

    @GetMapping({"/instances/{instanceId}/roles/{characNo}", "/profiles/{profileId}/roles/{characNo}"})
    public Result<List<RoleService.RoleVO>> get(@PathVariable(required = false) Long instanceId,
                                                @PathVariable(required = false) String profileId,
                                                @PathVariable int characNo) {
        DbConnection conn = connectionResolver.resolve(instanceId, profileId);
        return Result.success(roleService.getRoles(conn, characNo).stream()
                .filter(r -> r.getCharacNo() == characNo)
                .toList());
    }

    @PutMapping({"/instances/{instanceId}/roles/{characNo}/qp",
            "/profiles/{profileId}/roles/{characNo}/qp"})
    public Result<Void> updateQp(@PathVariable(required = false) Long instanceId,
                                 @PathVariable(required = false) String profileId,
                                 @PathVariable int characNo, @RequestBody UpdateQpDTO dto,
                                 HttpServletRequest request) {
        DbConnection conn = connectionResolver.resolve(instanceId, profileId);
        roleService.updateQp(conn, characNo, dto.getQp(), operator(request), request);
        return Result.success();
    }

    @PutMapping({"/instances/{instanceId}/roles/{characNo}/pvp",
            "/profiles/{profileId}/roles/{characNo}/pvp"})
    public Result<Void> updatePvp(@PathVariable(required = false) Long instanceId,
                                  @PathVariable(required = false) String profileId,
                                  @PathVariable int characNo, @Valid @RequestBody UpdatePvpDTO dto,
                                  HttpServletRequest request) {
        DbConnection conn = connectionResolver.resolve(instanceId, profileId);
        roleService.updatePvp(conn, characNo, dto.getWin(), dto.getPvpGrade(), dto.getPvpPoint(),
                operator(request), request);
        return Result.success();
    }

    @PostMapping({"/instances/{instanceId}/roles/{characNo}/email",
            "/profiles/{profileId}/roles/{characNo}/email"})
    public Result<Void> sendEmail(@PathVariable(required = false) Long instanceId,
                                  @PathVariable(required = false) String profileId,
                                  @PathVariable int characNo, @Valid @RequestBody RoleService.EmailReq dto,
                                  HttpServletRequest request) {
        DbConnection conn = connectionResolver.resolve(instanceId, profileId);
        roleService.sendEmail(conn, characNo, dto, operator(request), request);
        return Result.success();
    }

    @GetMapping({"/instances/{instanceId}/roles/{characNo}/tasks",
            "/profiles/{profileId}/roles/{characNo}/tasks"})
    public Result<List<Map<String, Object>>> tasks(@PathVariable(required = false) Long instanceId,
                                                   @PathVariable(required = false) String profileId,
                                                   @PathVariable int characNo) {
        DbConnection conn = connectionResolver.resolve(instanceId, profileId);
        return Result.success(roleService.getTasks(conn, characNo));
    }

    /** 道具型任务补偿：按 quests 字典自动把所需道具以 GM 邮件发给角色 */
    @PostMapping({"/instances/{instanceId}/roles/{characNo}/quests/{questIndex}/grant_items",
            "/profiles/{profileId}/roles/{characNo}/quests/{questIndex}/grant_items"})
    public Result<?> grantQuestItems(@PathVariable(required = false) Long instanceId,
                                     @PathVariable(required = false) String profileId,
                                     @PathVariable int characNo, @PathVariable int questIndex,
                                     HttpServletRequest request) {
        DbConnection conn = connectionResolver.resolve(instanceId, profileId);
        return Result.success(questItemService.grantItems(conn, characNo, questIndex,
                operator(request), request));
    }

    @PutMapping({"/instances/{instanceId}/roles/{characNo}/tasks",
            "/profiles/{profileId}/roles/{characNo}/tasks"})
    public Result<Void> resetTasks(@PathVariable(required = false) Long instanceId,
                                   @PathVariable(required = false) String profileId,
                                   @PathVariable int characNo, @RequestBody ResetTasksDTO dto,
                                   HttpServletRequest request) {
        DbConnection conn = connectionResolver.resolve(instanceId, profileId);
        roleService.resetTasks(conn, characNo, dto.getIds(), operator(request), request);
        return Result.success();
    }

    private String operator(HttpServletRequest request) {
        return request != null ? request.getRemoteAddr() : "unknown";
    }

    @Data
    public static class UpdateQpDTO {
        private int qp;
    }

    @Data
    public static class UpdatePvpDTO {
        private int win;
        private int pvpGrade;
        private int pvpPoint;
    }

    @Data
    public static class ResetTasksDTO {
        @NotNull
        private List<Integer> ids;
    }
}
