package com.gameplatform.plugin.dnftw.gamedb;

import com.gameplatform.plugin.service.SshTunnelService;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * 已解析的游戏库连接上下文（ADR-0003 多实例连接模型）。
 * <p>
 * 两个来源：
 * <ul>
 *   <li>自动解析（instanceId → 实例 configInfo.database / 裸变量回退），默认走 SSH 隧道</li>
 *   <li>连接档案（DbProfileResource，可直连或隧道；关联 instanceId 即接管该实例）</li>
 * </ul>
 * {@link #signature()} 为连接参数摘要，作为连接池缓存失效判据：参数变更（改密码/端口/SSH 配置）
 * 后签名变化，GameDbManager 据此销毁旧池重建。签名含敏感值，仅供内存比对，禁止输出日志。
 */
public record DbConnection(
        String sourceKey,
        boolean tunnel,
        Long tunnelHostId,
        SshTunnelService.SshEndpoint tunnelCredentials,
        String host,
        int port,
        String user,
        String password) {

    /** 自动实例来源（宿主机已登记，经 openByHost 隧道访问） */
    public static DbConnection forInstance(Long instanceId, Long hostId,
                                           String host, int port, String user, String password) {
        return new DbConnection("instance:" + instanceId, true, hostId, null, host, port, user, password);
    }

    /** 连接档案来源（隧道模式，经 openWithCredentials 访问宿主未登记的端点） */
    public static DbConnection forProfileTunnel(String profileId, SshTunnelService.SshEndpoint ssh,
                                                 String remoteHost, int port, String user, String password) {
        return new DbConnection("profile:" + profileId, true, null, ssh, remoteHost, port, user, password);
    }

    /** 连接档案来源（直连模式） */
    public static DbConnection forProfileDirect(String profileId,
                                                 String host, int port, String user, String password) {
        return new DbConnection("profile:" + profileId, false, null, null, host, port, user, password);
    }

    /** 连接参数签名（SHA-256 前 16 位十六进制）：任一连接参数变化即变化 */
    public String signature() {
        // 注意：不能用 SshEndpoint.toString()（平台已脱敏，凭据变更不产生签名变化），
        // 凭据原值仅参与内存哈希，禁止输出日志
        String ssh = tunnelCredentials == null ? "-"
                : tunnelCredentials.host() + ":" + tunnelCredentials.port() + ":" + tunnelCredentials.user()
                        + ":" + (tunnelCredentials.password() == null ? "" : tunnelCredentials.password())
                        + ":" + (tunnelCredentials.privateKey() == null ? "" : tunnelCredentials.privateKey());
        String raw = sourceKey + "|" + tunnel + "|" + tunnelHostId + "|" + ssh
                + "|" + host + "|" + port + "|" + user + "|" + (password == null ? "" : password);
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(raw.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 8; i++) {
                sb.append(String.format("%02x", digest[i]));
            }
            return sb.toString();
        } catch (Exception e) {
            // SHA-256 必然可用；退化为原始串哈希码
            return Integer.toHexString(raw.hashCode());
        }
    }
}
