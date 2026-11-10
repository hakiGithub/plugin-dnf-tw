package com.gameplatform.plugin.dnftw.gamedb;

import com.gameplatform.vo.InstanceVO;
import com.gameplatform.plugin.service.InstanceQueryService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 自动解析（ADR-0003）：instanceId → 实例登记信息推导数据库端点。
 * <p>
 * 解析链：
 * <ol>
 *   <li>校验 {@code instance.gameCode == dnf_tw}（防跨游戏越权探测）</li>
 *   <li>{@code configInfo.database}（宿主按 yml 声明组装，平台 ADR-0009）</li>
 *   <li>裸 compose 变量回退：{@code configInfo.MYSQL_PORT} / {@code DNF_DB_ROOT_PASSWORD}
 *       （组装机制上线前部署的老实例）</li>
 *   <li><b>密码缺失即失败</b>：不再内置默认密码。历史上这里兜底成生产凭据字面量，
 *       配置缺键时会静默连到错误数据库，比连接失败更难排查</li>
 * </ol>
 * 解析结果默认走 SSH 隧道（openByHost）：远端目标为宿主机视角回环地址，数据库端口无需对外暴露。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class InstanceDbResolver {

    private static final String GAME_CODE = "dnf_tw";
    /** 数据库默认落在实例所在主机本机（由 SSH 隧道转发的目标），不是凭据。 */
    private static final String DEFAULT_HOST = "127.0.0.1";
    /** DNF 台服镜像内 MySQL 固定监听 3000，这是**拓扑常量**而不是用户配置的兜底。 */
    private static final int DEFAULT_MYSQL_PORT = 3000;
    /** 默认账号名（镜像内置），密码必须由实例配置显式提供。 */
    private static final String DEFAULT_USER = "root";

    private final InstanceQueryService instanceQueryService;

    /** 按实例 ID 解析连接（不消费连接档案接管——接管判定在 DbConnectionResolver） */
    public DbConnection resolve(Long instanceId) {
        InstanceVO instance = instanceQueryService.getInstanceById(instanceId);
        if (instance == null) {
            throw new IllegalArgumentException("实例不存在: " + instanceId);
        }
        if (!GAME_CODE.equals(instance.getGameCode())) {
            throw new IllegalArgumentException(
                    "实例 " + instanceId + " 属于游戏 " + instance.getGameCode() + "，非 dnf_tw 实例");
        }
        Map<String, Object> configInfo = instance.getConfigInfo();
        Map<String, Object> database = configInfo != null ? asMap(configInfo.get("database")) : Map.of();

        String host = str(database.get("host"), DEFAULT_HOST);
        int port = intVal(database.get("port"),
                intVal(configInfo != null ? configInfo.get("MYSQL_PORT") : null, DEFAULT_MYSQL_PORT));
        String user = str(database.get("user"), DEFAULT_USER);

        // 密码必须显式提供：绝不用内置默认值。曾经这里兜底成 "88888888"（生产凭据字面量），
        // 配置缺键时会静默连到 127.0.0.1:3000 的 root/88888888——连错库比连不上更糟。
        String password = str(database.get("password"),
                configInfo != null ? str(configInfo.get("DNF_DB_ROOT_PASSWORD"), null) : null);
        if (password == null || password.isBlank()) {
            throw new IllegalStateException(
                    "实例 " + instanceId + " 缺少数据库密码：请在实例部署配置中设置 DNF_DB_ROOT_PASSWORD"
                            + "（或 configInfo.database.password），插件不再使用内置默认密码");
        }

        return DbConnection.forInstance(instanceId, instance.getHostId(), host, port, user, password);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asMap(Object value) {
        if (value instanceof Map<?, ?> map) {
            return (Map<String, Object>) map;
        }
        return Map.of();
    }

    private static String str(Object value, String fallback) {
        if (value == null) {
            return fallback;
        }
        String s = value.toString();
        return s.isBlank() ? fallback : s;
    }

    private static int intVal(Object value, int fallback) {
        if (value instanceof Number n) {
            return n.intValue();
        }
        if (value != null) {
            try {
                return Integer.parseInt(value.toString().trim());
            } catch (NumberFormatException ignore) {
                // 非数字取默认
            }
        }
        return fallback;
    }
}
