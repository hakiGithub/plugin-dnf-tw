package com.gameplatform.plugin.dnftw.gamedb;

/**
 * 连接源引用：页面路由或任务 payload 中的来源选择。
 * <p>
 * 这里只描述“用户选了哪类来源”；接管优先级、实例自动解析、隧道与连接池
 * 都由 {@link ConnectionSources} 背后的实现处理。
 */
public record ConnectionSource(Long instanceId, String profileId) {

    public static ConnectionSource of(Long instanceId, String profileId) {
        return new ConnectionSource(instanceId, profileId);
    }
}
