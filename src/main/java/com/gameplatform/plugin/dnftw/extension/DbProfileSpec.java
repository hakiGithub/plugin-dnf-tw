package com.gameplatform.plugin.dnftw.extension;

import lombok.Data;

/**
 * 连接档案业务字段（ADR-0003）：人工登记的数据库连接，可关联实例（关联即接管）
 * 或独立纳管平台外的服务器。
 * <p>
 * 敏感字段（dbPassword/sshPassword/sshPrivateKey）明文存储（与平台主机凭据先例一致），
 * 但 API 不回传明文，仅返回是否已设置；更新时传空表示保留旧值。
 */
@Data
public class DbProfileSpec {

    /** 数据库地址：直连模式为实际地址；隧道模式为 SSH 远端目标（远端机视角，默认 127.0.0.1） */
    private String dbHost = "127.0.0.1";

    /** 数据库端口 */
    private Integer dbPort = 3306;

    /** 数据库用户 */
    private String dbUser = "root";

    /** 数据库密码（敏感：不回传，更新留空保留） */
    private String dbPassword;

    /** 通道模式：tunnel（默认，SSH 隧道）| direct（直连） */
    private String tunnelMode = "tunnel";

    /** SSH 主机地址（隧道模式必填） */
    private String sshHost;

    /** SSH 端口（隧道模式） */
    private Integer sshPort = 22;

    /** SSH 用户（隧道模式必填） */
    private String sshUser;

    /** SSH 密码（敏感：不回传，更新留空保留；与 sshPrivateKey 至少一项） */
    private String sshPassword;

    /** SSH 私钥内容，OpenSSH/PEM（敏感：不回传，更新留空保留） */
    private String sshPrivateKey;

    /** 关联的平台实例 ID（可选）：关联后该实例的请求一律走本档案（接管语义） */
    private Long linkedInstanceId;
}
