package com.gameplatform.plugin.dnftw;

import org.pf4j.Plugin;
import org.pf4j.PluginWrapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * PF4J 插件入口：仅生命周期日志。
 */
public class DnfTwPlugin extends Plugin {

    private static final Logger log = LoggerFactory.getLogger(DnfTwPlugin.class);

    public DnfTwPlugin(PluginWrapper wrapper) {
        super(wrapper);
    }

    @Override
    public void start() {
        log.info("[dnf_tw] 插件启动");
    }

    @Override
    public void stop() {
        com.gameplatform.plugin.dnftw.gamedb.GameDbManager.releaseAllStatic();
        log.info("[dnf_tw] 插件停止，游戏库连接池已释放");
    }

    @Override
    public void delete() {
        log.info("[dnf_tw] 插件删除");
    }
}
