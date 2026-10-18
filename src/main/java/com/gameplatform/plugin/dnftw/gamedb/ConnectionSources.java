package com.gameplatform.plugin.dnftw.gamedb;

import com.gameplatform.plugin.dnftw.service.DbConnectionResolver;
import com.gameplatform.plugin.dnftw.service.DbProfileService;
import com.gameplatform.plugin.service.InstanceQueryService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 连接源总入口（ADR-0003）：一个来源引用进入，一套游戏库访问能力出来。
 * <p>
 * profileId 优先；instanceId 命中档案接管时走档案，否则自动解析。
 */
@Service
@RequiredArgsConstructor
public class ConnectionSources {

    private final DbConnectionResolver connectionResolver;
    private final GameDbManager gameDb;
    private final InstanceQueryService instanceQueryService;
    private final DbProfileService profileService;

    public GameDatabases open(Long instanceId, String profileId) {
        return open(ConnectionSource.of(instanceId, profileId));
    }

    public GameDatabases open(ConnectionSource source) {
        DbConnection connection = connectionResolver.resolve(source.instanceId(), source.profileId());
        return new GameDatabases(connection, gameDb, () -> displayName(connection));
    }

    public void releaseProfile(String profileId) {
        gameDb.release("profile:" + profileId);
    }

    public void releaseInstance(Long instanceId) {
        gameDb.release("instance:" + instanceId);
    }

    public void releaseAll() {
        gameDb.releaseAll();
    }

    private String displayName(DbConnection connection) {
        try {
            if (connection.sourceKey().startsWith("instance:")) {
                Long id = Long.valueOf(connection.sourceKey().substring("instance:".length()));
                var instance = instanceQueryService.getInstanceById(id);
                return instance != null && instance.getInstanceName() != null
                        ? instance.getInstanceName() : connection.sourceKey();
            }
            if (connection.sourceKey().startsWith("profile:")) {
                String id = connection.sourceKey().substring("profile:".length());
                var profile = profileService.get(id);
                return profile != null && profile.getName() != null
                        ? profile.getName() : connection.sourceKey();
            }
        } catch (Exception ignore) {
            // 名称解析失败不影响数据访问
        }
        return connection.sourceKey();
    }
}
