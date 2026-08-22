package com.gameplatform.plugin.dnftw.service;

import com.gameplatform.plugin.dnftw.gamedb.DbConnection;
import com.gameplatform.plugin.dnftw.gamedb.InstanceDbResolver;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 连接解析总入口（ADR-0003 优先级链）：
 * <pre>
 * 请求带 profileId   → 连接档案
 * 请求带 instanceId  → ① 档案 linkedInstanceId 命中 → 档案（关联即接管）
 *                    → ② 未命中 → 自动解析（configInfo.database → 裸变量回退）
 * </pre>
 */
@Service
@RequiredArgsConstructor
public class DbConnectionResolver {

    private final DbProfileService dbProfileService;
    private final InstanceDbResolver instanceDbResolver;

    public DbConnection resolve(Long instanceId, String profileId) {
        if (profileId != null) {
            return dbProfileService.toConnection(dbProfileService.requireProfile(profileId));
        }
        if (instanceId != null) {
            return dbProfileService.findLinkedByInstanceId(instanceId)
                    .map(dbProfileService::toConnection)
                    .orElseGet(() -> instanceDbResolver.resolve(instanceId));
        }
        throw new IllegalArgumentException("缺少实例 ID 或连接档案 ID");
    }
}
