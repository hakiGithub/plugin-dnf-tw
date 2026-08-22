package com.gameplatform.plugin.dnftw.controller;

import com.gameplatform.common.result.Result;
import com.gameplatform.plugin.dnftw.gamedb.DbConnection;
import com.gameplatform.plugin.dnftw.service.DbConnectionResolver;
import com.gameplatform.plugin.dnftw.service.RoleService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 物品代码（gold 字典），邮件发放时选择物品用。多实例路由（ADR-0003）。
 * 注册约定（PluginSpringContextFactory）：类级只取 value()[0] 且仅对类级去 /api 前缀，
 * 故双源路由必须放方法级相对路径。
 */
@Slf4j
@RestController
@RequestMapping("/api/plugin/dnf_tw")
@RequiredArgsConstructor
public class GoldController {

    private final RoleService roleService;
    private final DbConnectionResolver connectionResolver;

    @GetMapping({"/instances/{instanceId}/gold", "/profiles/{profileId}/gold"})
    public Result<Map<String, Object>> list(@PathVariable(required = false) Long instanceId,
                                            @PathVariable(required = false) String profileId,
                                            @RequestParam(required = false) String name,
                                            @RequestParam(defaultValue = "1") int page,
                                            @RequestParam(defaultValue = "20") int size) {
        DbConnection conn = connectionResolver.resolve(instanceId, profileId);
        return Result.success(roleService.listGold(conn, name, page, size));
    }
}
