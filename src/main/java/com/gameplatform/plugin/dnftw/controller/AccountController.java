package com.gameplatform.plugin.dnftw.controller;

import com.gameplatform.common.result.Result;
import com.gameplatform.plugin.dnftw.gamedb.DbConnection;
import com.gameplatform.plugin.dnftw.service.AccountService;
import com.gameplatform.plugin.dnftw.service.DbConnectionResolver;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * 账号管理。多实例路由（ADR-0003）：/instances/{instanceId}/... 与 /profiles/{profileId}/... 同构，
 * 二选一传入，由 {@link DbConnectionResolver} 按优先级链解析（档案接管 > 自动解析）。
 * <p>
 * 注册约定（PluginSpringContextFactory）：类级只取 value()[0] 且仅对类级去 /api 前缀，
 * 故双源路由必须放方法级相对路径。
 */
@Slf4j
@RestController
@RequestMapping("/api/plugin/dnf_tw")
@RequiredArgsConstructor
public class AccountController {

    private final AccountService accountService;
    private final DbConnectionResolver connectionResolver;
    private final com.gameplatform.plugin.dnftw.service.RoleService roleService;

    @GetMapping({"/instances/{instanceId}/accounts", "/profiles/{profileId}/accounts"})
    public Result<Map<String, Object>> list(@PathVariable(required = false) Long instanceId,
                                            @PathVariable(required = false) String profileId,
                                            @RequestParam(required = false) String uid,
                                            @RequestParam(defaultValue = "false") boolean hasRoles,
                                            @RequestParam(defaultValue = "1") int page,
                                            @RequestParam(defaultValue = "20") int size) {
        DbConnection conn = connectionResolver.resolve(instanceId, profileId);
        return Result.success(accountService.list(conn, uid, hasRoles, page, size));
    }

    @PostMapping({"/instances/{instanceId}/accounts", "/profiles/{profileId}/accounts"})
    public Result<Void> create(@PathVariable(required = false) Long instanceId,
                               @PathVariable(required = false) String profileId,
                               @Valid @RequestBody CreateAccountDTO dto, HttpServletRequest request) {
        DbConnection conn = connectionResolver.resolve(instanceId, profileId);
        accountService.create(conn, dto.getAccountName(), dto.getPassword(), dto.getQq(),
                operator(request), request);
        return Result.success();
    }

    @PutMapping({"/instances/{instanceId}/accounts/{uid}", "/profiles/{profileId}/accounts/{uid}"})
    public Result<Void> update(@PathVariable(required = false) Long instanceId,
                               @PathVariable(required = false) String profileId,
                               @PathVariable int uid, @RequestBody UpdateAccountDTO dto,
                               HttpServletRequest request) {
        DbConnection conn = connectionResolver.resolve(instanceId, profileId);
        accountService.update(conn, uid, dto.getQq(), operator(request), request);
        return Result.success();
    }

    @DeleteMapping({"/instances/{instanceId}/accounts/{uid}", "/profiles/{profileId}/accounts/{uid}"})
    public Result<Void> delete(@PathVariable(required = false) Long instanceId,
                               @PathVariable(required = false) String profileId,
                               @PathVariable int uid, HttpServletRequest request) {
        DbConnection conn = connectionResolver.resolve(instanceId, profileId);
        accountService.delete(conn, uid, operator(request), request);
        return Result.success();
    }

    @PostMapping({"/instances/{instanceId}/accounts/{uid}/change_password",
            "/profiles/{profileId}/accounts/{uid}/change_password"})
    public Result<Void> changePassword(@PathVariable(required = false) Long instanceId,
                                       @PathVariable(required = false) String profileId,
                                       @PathVariable int uid, @Valid @RequestBody PasswordDTO dto,
                                       HttpServletRequest request) {
        if (!dto.getPassword().equals(dto.getCheckPassword())) {
            return Result.fail("两次输入的密码不一致");
        }
        DbConnection conn = connectionResolver.resolve(instanceId, profileId);
        accountService.changePassword(conn, uid, dto.getPassword(), operator(request), request);
        return Result.success();
    }

    /** 充值：直接设置为给定值（源项目语义）。option: cera | cera_point */
    @PostMapping({"/instances/{instanceId}/accounts/{uid}/recharge",
            "/profiles/{profileId}/accounts/{uid}/recharge"})
    public Result<Void> recharge(@PathVariable(required = false) Long instanceId,
                                 @PathVariable(required = false) String profileId,
                                 @PathVariable int uid, @Valid @RequestBody RechargeDTO dto,
                                 HttpServletRequest request) {
        DbConnection conn = connectionResolver.resolve(instanceId, profileId);
        accountService.recharge(conn, uid, dto.getCeraOption(), dto.getValue(), dto.getNumber(),
                operator(request), request);
        return Result.success();
    }

    @PostMapping({"/instances/{instanceId}/accounts/{uid}/reset_create_charac",
            "/profiles/{profileId}/accounts/{uid}/reset_create_charac"})
    public Result<Void> resetCreateCharac(@PathVariable(required = false) Long instanceId,
                                          @PathVariable(required = false) String profileId,
                                          @PathVariable int uid, HttpServletRequest request) {
        DbConnection conn = connectionResolver.resolve(instanceId, profileId);
        accountService.resetCreateCharac(conn, uid, operator(request), request);
        return Result.success();
    }

    @GetMapping({"/instances/{instanceId}/accounts/{uid}/roles",
            "/profiles/{profileId}/accounts/{uid}/roles"})
    public Result<?> roles(@PathVariable(required = false) Long instanceId,
                           @PathVariable(required = false) String profileId,
                           @PathVariable int uid) {
        DbConnection conn = connectionResolver.resolve(instanceId, profileId);
        return Result.success(roleService.getRoles(conn, uid));
    }

    private String operator(HttpServletRequest request) {
        return request != null ? request.getRemoteAddr() : "unknown";
    }

    @Data
    public static class CreateAccountDTO {
        @NotBlank
        private String accountName;
        @NotBlank
        private String password;
        @NotBlank
        private String checkPassword;
        private String qq;
    }

    @Data
    public static class UpdateAccountDTO {
        private String qq;
    }

    @Data
    public static class PasswordDTO {
        @NotBlank
        private String password;
        @NotBlank
        private String checkPassword;
    }

    @Data
    public static class RechargeDTO {
        @NotBlank
        private String ceraOption;
        @NotNull
        private Integer value;
        private Integer number;
    }
}
