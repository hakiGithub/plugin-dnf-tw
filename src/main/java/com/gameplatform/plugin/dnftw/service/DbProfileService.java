package com.gameplatform.plugin.dnftw.service;

import com.gameplatform.plugin.dnftw.extension.DbProfileResource;
import com.gameplatform.plugin.dnftw.extension.DbProfileSpec;
import com.gameplatform.plugin.dnftw.gamedb.DbConnection;
import com.gameplatform.plugin.extension.ExtensionClient;
import com.gameplatform.plugin.service.SshTunnelService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 连接档案服务（ADR-0003）：CRUD + 关联即接管 + 转连接上下文。
 * <p>
 * 档案关联某 instanceId 后，该实例请求一律走档案（含 SSH 隧道），自动解析对它不再生效
 * （接管判定在 DbConnectionResolver）。资源 ID 为平台雪花字符串（ExtensionClient 契约）。
 */
@Service
@RequiredArgsConstructor
public class DbProfileService {

    public static final String MODE_TUNNEL = "tunnel";
    public static final String MODE_DIRECT = "direct";

    private final ExtensionClient extensionClient;

    /** 档案缓存（profileId → 资源）：接管判定每次请求都要查，避免逐请求落库 */
    private final Map<String, DbProfileResource> cache = new ConcurrentHashMap<>();

    @Data
    public static class ProfileVO {
        private String id;
        private String name;
        private DbProfileSpec spec;
        private Boolean dbPasswordSet;
        private Boolean sshPasswordSet;
        private Boolean sshPrivateKeySet;
        private Integer version;
    }

    public List<ProfileVO> list() {
        return extensionClient.listAll(DbProfileResource.class).stream()
                .map(this::toVO)
                .toList();
    }

    public ProfileVO get(String profileId) {
        return toVO(requireProfile(profileId));
    }

    public ProfileVO create(String name, DbProfileSpec spec) {
        validate(spec);
        DbProfileResource r = new DbProfileResource();
        r.setName(name);
        r.setSpec(spec);
        extensionClient.create(r); // 框架回填 id/groupName/kind/version
        cache.put(r.getId(), r);
        return toVO(r);
    }

    public ProfileVO update(String profileId, String name, DbProfileSpec spec) {
        DbProfileResource existing = requireProfile(profileId);
        // 敏感字段留空保留旧值（前端不回传明文，只能传空或新值）
        if (spec.getDbPassword() == null || spec.getDbPassword().isBlank()) {
            spec.setDbPassword(existing.getSpec().getDbPassword());
        }
        if (spec.getSshPassword() == null || spec.getSshPassword().isBlank()) {
            spec.setSshPassword(existing.getSpec().getSshPassword());
        }
        if (spec.getSshPrivateKey() == null || spec.getSshPrivateKey().isBlank()) {
            spec.setSshPrivateKey(existing.getSpec().getSshPrivateKey());
        }
        validate(spec);
        existing.setName(name);
        existing.setSpec(spec);
        extensionClient.update(existing); // 乐观锁：version 递增
        cache.remove(profileId);          // 失效缓存，下次读取取新 version
        return get(profileId);
    }

    public void delete(String profileId) {
        extensionClient.deleteById(DbProfileResource.class, profileId);
        cache.remove(profileId);
    }

    /** 接管判定：查找关联了指定实例的档案（未命中返回 empty，走自动解析） */
    public Optional<DbProfileResource> findLinkedByInstanceId(Long instanceId) {
        return extensionClient.listAll(DbProfileResource.class).stream()
                .filter(r -> r.getSpec() != null && instanceId.equals(r.getSpec().getLinkedInstanceId()))
                .findFirst();
    }

    /** 档案转连接上下文 */
    public DbConnection toConnection(DbProfileResource profile) {
        DbProfileSpec spec = profile.getSpec();
        if (spec == null) {
            throw new IllegalArgumentException("连接档案 " + profile.getId() + " 缺少配置");
        }
        int port = spec.getDbPort() != null ? spec.getDbPort() : 3306;
        String dbHost = spec.getDbHost() != null && !spec.getDbHost().isBlank()
                ? spec.getDbHost() : "127.0.0.1";
        String password = spec.getDbPassword() != null ? spec.getDbPassword() : "";

        if (MODE_DIRECT.equals(spec.getTunnelMode())) {
            return DbConnection.forProfileDirect(profile.getId(), dbHost, port, spec.getDbUser(), password);
        }

        // 隧道模式：SSH 凭据由插件自存，经 openWithCredentials 过境使用（宿主不持久化）
        int sshPort = spec.getSshPort() != null ? spec.getSshPort() : 22;
        SshTunnelService.SshEndpoint endpoint = new SshTunnelService.SshEndpoint(
                spec.getSshHost(), sshPort, spec.getSshUser(),
                spec.getSshPassword(), spec.getSshPrivateKey());
        return DbConnection.forProfileTunnel(profile.getId(), endpoint, dbHost, port,
                spec.getDbUser(), password);
    }

    /** 按ID取档案（不存在抛 IllegalArgumentException） */
    public DbProfileResource requireProfile(String profileId) {
        DbProfileResource cached = cache.get(profileId);
        if (cached != null) {
            return cached;
        }
        DbProfileResource r = extensionClient.getById(DbProfileResource.class, profileId)
                .orElseThrow(() -> new IllegalArgumentException("连接档案不存在: " + profileId));
        cache.put(profileId, r);
        return r;
    }

    private void validate(DbProfileSpec spec) {
        if (spec.getDbPort() == null || spec.getDbPort() <= 0 || spec.getDbPort() > 65535) {
            throw new IllegalArgumentException("数据库端口不合法");
        }
        if (spec.getDbUser() == null || spec.getDbUser().isBlank()) {
            throw new IllegalArgumentException("数据库用户不能为空");
        }
        if (MODE_DIRECT.equals(spec.getTunnelMode())) {
            return;
        }
        // 隧道模式校验 SSH 必填项
        if (spec.getSshHost() == null || spec.getSshHost().isBlank()) {
            throw new IllegalArgumentException("隧道模式必须填写 SSH 主机");
        }
        if (spec.getSshUser() == null || spec.getSshUser().isBlank()) {
            throw new IllegalArgumentException("隧道模式必须填写 SSH 用户");
        }
        boolean hasPassword = spec.getSshPassword() != null && !spec.getSshPassword().isBlank();
        boolean hasKey = spec.getSshPrivateKey() != null && !spec.getSshPrivateKey().isBlank();
        if (!hasPassword && !hasKey) {
            throw new IllegalArgumentException("SSH 密码与私钥至少填写一项");
        }
    }

    /** VO 转换：脱敏——敏感字段置空，返回"已设置"标志 */
    private ProfileVO toVO(DbProfileResource r) {
        ProfileVO vo = new ProfileVO();
        vo.setId(r.getId());
        vo.setName(r.getName());
        vo.setVersion(r.getVersion());
        DbProfileSpec spec = r.getSpec();
        if (spec != null) {
            vo.setDbPasswordSet(spec.getDbPassword() != null && !spec.getDbPassword().isBlank());
            vo.setSshPasswordSet(spec.getSshPassword() != null && !spec.getSshPassword().isBlank());
            vo.setSshPrivateKeySet(spec.getSshPrivateKey() != null && !spec.getSshPrivateKey().isBlank());
            DbProfileSpec masked = new DbProfileSpec();
            masked.setDbHost(spec.getDbHost());
            masked.setDbPort(spec.getDbPort());
            masked.setDbUser(spec.getDbUser());
            masked.setTunnelMode(spec.getTunnelMode());
            masked.setSshHost(spec.getSshHost());
            masked.setSshPort(spec.getSshPort());
            masked.setSshUser(spec.getSshUser());
            masked.setLinkedInstanceId(spec.getLinkedInstanceId());
            vo.setSpec(masked);
        }
        return vo;
    }
}
