package com.gameplatform.plugin.dnftw;

import com.gameplatform.plugin.context.PluginContext;
import com.gameplatform.plugin.extension.GameEnhancementExtension;
import com.gameplatform.plugin.extension.PluginMenuDeclaration;
import com.gameplatform.plugin.dnftw.gamedb.GameDbManager;
import lombok.extern.slf4j.Slf4j;
import org.pf4j.Extension;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * dnf_tw 游戏增强扩展点实现。
 * <p>
 * 菜单声明（ADR-0001）：宿主不预置菜单，全部由 getMenus() 提供；
 * path 与 frontend/src/router/index.ts 严格对齐。
 * <p>
 * 多实例连接模型（ADR-0003）：连接信息两源（自动解析 / 连接档案），无插件级配置项
 * （原 dTaiwan* 环境变量单实例模式已随多实例改造移除）。
 */
@Slf4j
@Extension
public class DnfTwExtension implements GameEnhancementExtension {

    @Override
    public String getGameCode() {
        return "dnf_tw";
    }

    @Override
    public String getGameName() {
        return "DNF 台服";
    }

    @Override
    public String getVersion() {
        return "1.0.0-SNAPSHOT";
    }

    @Override
    public String getDescription() {
        return "DNF 台服私服 GM 管理（多实例：账号/角色/充值/邮件/任务/日志/仪表盘/连接管理），移植自 dnf-console";
    }

    @Override
    public String getBasePackage() {
        return "com.gameplatform.plugin.dnftw";
    }

    @Override
    public Map<String, Object> getManifest() {
        Map<String, Object> manifest = new HashMap<>();
        manifest.put("gameCode", getGameCode());
        manifest.put("gameName", getGameName());
        manifest.put("version", getVersion());
        manifest.put("description", getDescription());

        Map<String, String> apiEndpoints = new HashMap<>();
        apiEndpoints.put("overview", "/api/plugin/dnf_tw/dashboard/overview");
        apiEndpoints.put("connections", "/api/plugin/dnf_tw/connections");
        // 业务端点按连接源路由：/instances/{instanceId}/... 或 /profiles/{profileId}/...
        apiEndpoints.put("accounts", "/api/plugin/dnf_tw/instances/{instanceId}/accounts");
        apiEndpoints.put("roles", "/api/plugin/dnf_tw/instances/{instanceId}/roles");
        apiEndpoints.put("gold", "/api/plugin/dnf_tw/instances/{instanceId}/gold");
        apiEndpoints.put("logs", "/api/plugin/dnf_tw/logs");
        manifest.put("apiEndpoints", apiEndpoints);
        return manifest;
    }

    @Override
    public List<PluginMenuDeclaration> getMenus() {
        return List.of(
                PluginMenuDeclaration.builder()
                        .title("仪表盘").path("/dashboard").icon("Odometer").order(1)
                        .requireInstance(Boolean.FALSE).build(),
                PluginMenuDeclaration.builder()
                        .title("连接管理").path("/connections").icon("Link").order(2)
                        .requireInstance(Boolean.FALSE).build(),
                PluginMenuDeclaration.builder()
                        .title("账号管理").path("/accounts").icon("User").order(3)
                        .requireInstance(Boolean.FALSE).build(),
                PluginMenuDeclaration.builder()
                        .title("角色管理").path("/roles").icon("Avatar").order(4)
                        .requireInstance(Boolean.FALSE).build(),
                PluginMenuDeclaration.builder()
                        .title("邮件发放").path("/email").icon("Message").order(5)
                        .requireInstance(Boolean.FALSE).build(),
                PluginMenuDeclaration.builder()
                        .title("在线监控").path("/online").icon("Monitor").order(6)
                        .requireInstance(Boolean.FALSE).build(),
                PluginMenuDeclaration.builder()
                        .title("活动管理").path("/activities").icon("Calendar").order(7)
                        .requireInstance(Boolean.FALSE).build(),
                PluginMenuDeclaration.builder()
                        .title("拍卖行").path("/auction").icon("ShoppingCart").order(8)
                        .requireInstance(Boolean.FALSE).build(),
                PluginMenuDeclaration.builder()
                        .title("字典管理").path("/pvf").icon("Collection").order(9)
                        .requireInstance(Boolean.FALSE).build(),
                PluginMenuDeclaration.builder()
                        .title("版本管理").path("/server-version").icon("Box").order(10)
                        .requireInstance(Boolean.FALSE).build(),
                PluginMenuDeclaration.builder()
                        .title("日志查询").path("/logs").icon("Document").order(11)
                        .requireInstance(Boolean.FALSE).build()
        );
    }

    @Override
    public void onLoad(PluginContext ctx) {
        log.info("[dnf_tw] 加载完成（多实例连接模型，ADR-0003：自动解析 / 连接档案两源）");
    }

    /** 实例删除：释放该实例的连接池与 SSH 隧道（接管档案的连接独立保留，用户自行清理档案） */
    @Override
    public void onInstanceDelete(Long instanceId) {
        log.info("[dnf_tw] 实例 {} 已删除，释放其连接资源", instanceId);
        GameDbManager.releaseStatic("instance:" + instanceId);
    }

    /** 实例配置更新（改密码/端口等）：主动失效旧池，下次访问按新参数重建（签名缓存亦兜底） */
    @Override
    public void onInstanceUpdate(Long instanceId, Map<String, Object> config) {
        log.info("[dnf_tw] 实例 {} 配置更新，失效其连接上下文", instanceId);
        GameDbManager.releaseStatic("instance:" + instanceId);
    }

    @Override
    public void onUnload() {
        log.info("[dnf_tw] 卸载，释放全部连接池与隧道");
        GameDbManager.releaseAllStatic();
    }
}
