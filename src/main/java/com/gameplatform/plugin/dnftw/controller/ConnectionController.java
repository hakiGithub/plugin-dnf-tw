package com.gameplatform.plugin.dnftw.controller;

import com.gameplatform.vo.InstanceVO;
import com.gameplatform.common.result.Result;
import com.gameplatform.plugin.dnftw.extension.DbProfileSpec;
import com.gameplatform.plugin.dnftw.gamedb.DbConnection;
import com.gameplatform.plugin.dnftw.gamedb.GameDbManager;
import com.gameplatform.plugin.dnftw.service.DbConnectionResolver;
import com.gameplatform.plugin.dnftw.service.DbProfileService;
import com.gameplatform.plugin.service.InstanceQueryService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 连接管理（ADR-0003）：连接源列表（实例切换器数据源）+ 连接档案 CRUD + 连接测试。
 */
@Slf4j
@RestController
@RequestMapping("/api/plugin/dnf_tw/connections")
@RequiredArgsConstructor
public class ConnectionController {

    private final InstanceQueryService instanceQueryService;
    private final DbProfileService dbProfileService;
    private final DbConnectionResolver connectionResolver;
    private final GameDbManager gameDb;

    /** 切换器连接源项：kind=instance（自动）| profile（档案） */
    @Data
    public static class ConnectionItem {
        private String sourceKey;
        private String name;
        private String kind;
        private Long instanceId;
        private String profileId;
        private Long linkedInstanceId;
        private String tunnelMode;   // 档案：tunnel | direct；实例固定 tunnel
        private Boolean takeover;    // 实例项：是否被档案接管
        private String dbHost;       // 档案：展示用（脱敏 spec）
        private String dbUser;       // 档案：展示用（脱敏 spec）
    }

    /** 连接源列表：自动实例（标注接管状态）+ 全部档案 */
    @GetMapping
    public Result<List<ConnectionItem>> list() {
        List<ConnectionItem> items = new ArrayList<>();
        Map<Long, Boolean> takenOver = new HashMap<>();
        for (DbProfileService.ProfileVO p : dbProfileService.list()) {
            if (p.getSpec() != null && p.getSpec().getLinkedInstanceId() != null) {
                takenOver.put(p.getSpec().getLinkedInstanceId(), true);
            }
        }

        for (InstanceVO inst : instanceQueryService.listByGameCode("dnf_tw")) {
            ConnectionItem item = new ConnectionItem();
            item.setSourceKey("instance:" + inst.getId());
            item.setKind("instance");
            item.setInstanceId(inst.getId());
            item.setName(inst.getInstanceName());
            item.setTunnelMode("tunnel");
            item.setTakeover(takenOver.getOrDefault(inst.getId(), false));
            items.add(item);
        }

        for (DbProfileService.ProfileVO p : dbProfileService.list()) {
            ConnectionItem item = new ConnectionItem();
            item.setSourceKey("profile:" + p.getId());
            item.setKind("profile");
            item.setProfileId(p.getId());
            item.setName(p.getName());
            item.setTunnelMode(p.getSpec() != null && "direct".equals(p.getSpec().getTunnelMode())
                    ? "direct" : "tunnel");
            if (p.getSpec() != null) {
                item.setLinkedInstanceId(p.getSpec().getLinkedInstanceId());
                item.setDbHost(p.getSpec().getDbHost());
                item.setDbUser(p.getSpec().getDbUser());
            }
            items.add(item);
        }
        return Result.success(items);
    }

    @GetMapping("/profiles/{profileId}")
    public Result<DbProfileService.ProfileVO> getProfile(@PathVariable String profileId) {
        return Result.success(dbProfileService.get(profileId));
    }

    @PostMapping("/profiles")
    public Result<DbProfileService.ProfileVO> createProfile(@Valid @RequestBody ProfileDTO dto) {
        return Result.success(dbProfileService.create(dto.getName(), dto.getSpec()));
    }

    @PutMapping("/profiles/{profileId}")
    public Result<DbProfileService.ProfileVO> updateProfile(@PathVariable String profileId,
                                                            @Valid @RequestBody ProfileDTO dto) {
        return Result.success(dbProfileService.update(profileId, dto.getName(), dto.getSpec()));
    }

    @DeleteMapping("/profiles/{profileId}")
    public Result<Void> deleteProfile(@PathVariable String profileId) {
        dbProfileService.delete(profileId);
        gameDb.release("profile:" + profileId);
        return Result.success();
    }

    /** 连接测试：失败自动重建（隧道自愈）后再测一次 */
    @PostMapping("/test")
    public Result<Map<String, Object>> test(@RequestParam(required = false) Long instanceId,
                                            @RequestParam(required = false) String profileId) {
        DbConnection conn = connectionResolver.resolve(instanceId, profileId);
        boolean ok = gameDb.healthCheck(conn);
        if (!ok) {
            gameDb.rebuild(conn);
            ok = gameDb.healthCheck(conn);
        }
        Map<String, Object> resp = new HashMap<>();
        resp.put("connected", ok);
        resp.put("sourceKey", conn.sourceKey());
        return Result.success(resp);
    }

    @Data
    public static class ProfileDTO {
        @NotBlank
        private String name;
        @Valid
        private DbProfileSpec spec;
    }
}
