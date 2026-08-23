package com.gameplatform.plugin.dnftw.gamedb;

import com.gameplatform.plugin.service.SshTunnelService;
import com.mysql.cj.jdbc.MysqlDataSource;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 多实例连接池管理（ADR-0003，取代单实例 GameDb）。
 * <p>
 * 按 {@code sourceKey}（instance:N / profile:N）缓存连接上下文，每来源 × 每库一个
 * Hikari 池（SQL 不带库名前缀，保持 default-schema 语义）。池与隧道按
 * {@link DbConnection#signature()} 缓存：参数变更后首次访问自动销毁旧池重建。
 * <ul>
 *   <li>懒创建：首次访问才开隧道/建池，连接失败延迟到使用时暴露</li>
 *   <li>隧道：自动实例 openByHost（平台凭据）；档案 openWithCredentials（插件自带凭据）。
 *       平台按 (ownerPluginId, 凭据来源, remoteHost, remotePort) 去重并引用计数，
 *       本管理器每来源只持一个句柄，销毁时 close 递减计数</li>
 *   <li>断线兜底：Hikari 池内 connection 校验；隧道断开由
 *       {@link #rebuild(DbConnection)} 强制重建（连接测试失败时自动触发一次）</li>
 *   <li>插件 onUnload / 实例删除经 {@link #release(String)} / {@link #releaseAll()} 释放</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class GameDbManager {

    /** Q5 决议：每库池上限 2（每实例 5 库共 10 连接），GM 工具并发足够 */
    private static final int POOL_SIZE = 2;

    private final SshTunnelService sshTunnelService;

    /** 静态持有（扩展点钩子非 Spring bean，经静态入口释放；项目先例：旧 GameDb.registerInstance） */
    private static volatile GameDbManager instance;

    /** sourceKey → 连接上下文（含隧道句柄与已建池） */
    private final Map<String, SourceContext> contexts = new ConcurrentHashMap<>();
    /** sourceKey 级锁：保护同来源的创建/失效/重建串行化 */
    private final Map<String, Object> locks = new ConcurrentHashMap<>();

    @PostConstruct
    void registerInstance() {
        instance = this;
    }

    /** 实例删除/更新钩子：释放该实例的池与隧道（幂等） */
    public static void releaseStatic(String sourceKey) {
        GameDbManager m = instance;
        if (m != null) {
            m.release(sourceKey);
        }
    }

    /** 插件卸载钩子：释放全部池与隧道（平台另有兜底） */
    public static void releaseAllStatic() {
        GameDbManager m = instance;
        if (m != null) {
            m.releaseAll();
        }
    }

    private static class SourceContext {
        final DbConnection conn;
        final String signature;
        final Map<String, JdbcTemplate> templates = new ConcurrentHashMap<>();
        volatile SshTunnelService.TunnelHandle tunnel;

        SourceContext(DbConnection conn) {
            this.conn = conn;
            this.signature = conn.signature();
        }
    }

    public JdbcTemplate dTaiwan(DbConnection conn) {
        return of(conn, GameDbs.D_TAIWAN);
    }

    public JdbcTemplate taiwanCain(DbConnection conn) {
        return of(conn, GameDbs.TAIWAN_CAIN);
    }

    public JdbcTemplate taiwanCain2nd(DbConnection conn) {
        return of(conn, GameDbs.TAIWAN_CAIN_2ND);
    }

    public JdbcTemplate taiwanBilling(DbConnection conn) {
        return of(conn, GameDbs.TAIWAN_BILLING);
    }

    public JdbcTemplate taiwanLogin(DbConnection conn) {
        return of(conn, GameDbs.TAIWAN_LOGIN);
    }

    /** 连接测试：任一库失败返回 false */
    public boolean healthCheck(DbConnection conn) {
        try {
            for (String db : GameDbs.ALL) {
                of(conn, db).queryForObject("SELECT 1", Integer.class);
            }
            return true;
        } catch (Exception e) {
            log.warn("[dnf_tw] 连接测试失败 source={}: {}", conn.sourceKey(), e.getMessage());
            return false;
        }
    }

    /** 强制销毁并重建来源上下文（隧道断开后的恢复路径：close 句柄递减引用计数，重开新隧道） */
    public void rebuild(DbConnection conn) {
        synchronized (lockOf(conn.sourceKey())) {
            SourceContext old = contexts.remove(conn.sourceKey());
            if (old != null) {
                destroyQuietly(old);
            }
        }
    }

    /** 释放指定来源（实例删除钩子）；对未建上下文调用无副作用 */
    public void release(String sourceKey) {
        synchronized (lockOf(sourceKey)) {
            SourceContext ctx = contexts.remove(sourceKey);
            if (ctx != null) {
                destroyQuietly(ctx);
            }
        }
    }

    /** 释放全部来源（插件卸载钩子） */
    public void releaseAll() {
        for (Map.Entry<String, SourceContext> e : contexts.entrySet()) {
            synchronized (lockOf(e.getKey())) {
                SourceContext ctx = contexts.remove(e.getKey());
                if (ctx != null) {
                    destroyQuietly(ctx);
                }
            }
        }
    }

    private JdbcTemplate of(DbConnection conn, String db) {
        SourceContext ctx = obtainContext(conn);
        return ctx.templates.computeIfAbsent(db, k -> buildTemplate(ctx, db));
    }

    /** 任意库名模板（dnf_gm_tool / frida / taiwan_cain_auction_gold 等，ADR-0009/0010） */
    public JdbcTemplate database(DbConnection conn, String db) {
        return of(conn, db);
    }

    /** 取（或按签名失效重建）来源上下文 */
    private SourceContext obtainContext(DbConnection conn) {
        String key = conn.sourceKey();
        synchronized (lockOf(key)) {
            SourceContext ctx = contexts.get(key);
            if (ctx == null) {
                ctx = createContext(conn);
                contexts.put(key, ctx);
            } else if (!ctx.signature.equals(conn.signature())) {
                // 连接参数已变（改密码/端口/SSH 配置）：销毁旧池重建
                log.info("[dnf_tw] 连接参数变更，重建连接上下文 source={}", key);
                contexts.remove(key);
                destroyQuietly(ctx);
                ctx = createContext(conn);
                contexts.put(key, ctx);
            }
            return ctx;
        }
    }

    private SourceContext createContext(DbConnection conn) {
        SourceContext ctx = new SourceContext(conn);
        if (conn.tunnel()) {
            ctx.tunnel = openTunnel(conn);
        }
        return ctx;
    }

    private SshTunnelService.TunnelHandle openTunnel(DbConnection conn) {
        if (conn.tunnelHostId() != null) {
            return sshTunnelService.openByHost(conn.tunnelHostId(), conn.host(), conn.port());
        }
        return sshTunnelService.openWithCredentials(conn.tunnelCredentials(), conn.host(), conn.port());
    }

    private JdbcTemplate buildTemplate(SourceContext ctx, String db) {
        DbConnection conn = ctx.conn;
        // 隧道场景连接本机随机端口（句柄 localPort）；直连场景用原端点
        String host = ctx.tunnel != null ? "127.0.0.1" : conn.host();
        int port = ctx.tunnel != null ? ctx.tunnel.localPort() : conn.port();

        HikariConfig cfg = new HikariConfig();
        // 类加载器隔离（gotchas）：HikariCP 由宿主提供，走 DriverManager 时调用方类加载器
        // 看不到插件 shaded 的 MySQL 驱动（No suitable driver）。改为在本类（插件类加载器）
        // 直接实例化 MysqlDataSource 交给 Hikari 包装，绕开 DriverManager 注册发现机制。
        MysqlDataSource ds = new MysqlDataSource();
        // 注意括号：formatted 必须作用于整个拼接串（此前误绑定到第二段字面量，
        // %s:%d 未替换导致 MySQL URL 解析器报 URLDecoder 错误）
        ds.setURL(("jdbc:mysql://%s:%d/%s?useUnicode=true&characterEncoding=utf8&useSSL=false"
                        + "&allowPublicKeyRetrieval=true&serverTimezone=Asia/Shanghai"
                        // 批量 INSERT 改写为 multi-value（gold 字典 8.4 万行导入依赖，否则逐行往返极慢）
                        + "&rewriteBatchedStatements=true")
                .formatted(host, port, db));
        ds.setUser(conn.user());
        ds.setPassword(conn.password());
        cfg.setDataSource(ds);
        cfg.setMaximumPoolSize(POOL_SIZE);
        // 经隧道建连实测 ~5s：预算 5s 时"校验失败 + 重建"必超时（5012ms 报错根因）
        cfg.setConnectionTimeout(30_000);
        // 游戏库会话空闲约 5 分钟即被服务器/隧道断开：池内连接每 60s 探活保命，
        // 240s 强制轮换（keepalive < maxLifetime），彻底规避"取出即死"的陈旧连接
        cfg.setKeepaliveTime(60_000);
        cfg.setMaxLifetime(240_000);
        cfg.setPoolName("dnf-tw-" + conn.sourceKey() + "-" + db);
        return new JdbcTemplate(new HikariDataSource(cfg));
    }

    private void destroyQuietly(SourceContext ctx) {
        ctx.templates.values().forEach(t -> {
            try {
                ((HikariDataSource) t.getDataSource()).close();
            } catch (Exception ignore) {
                // 关闭失败不影响后续清理
            }
        });
        ctx.templates.clear();
        if (ctx.tunnel != null) {
            try {
                sshTunnelService.close(ctx.tunnel); // 引用计数递减，归零才真正关闭
            } catch (Exception ignore) {
                // 平台另有插件卸载/删主机兜底
            }
        }
    }

    private Object lockOf(String sourceKey) {
        return locks.computeIfAbsent(sourceKey, k -> new Object());
    }
}
