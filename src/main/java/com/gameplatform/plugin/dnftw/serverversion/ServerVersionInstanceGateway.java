package com.gameplatform.plugin.dnftw.serverversion;

import java.util.List;

public interface ServerVersionInstanceGateway {

    StartupScriptFix prepareStartupScript(long instanceId,
                                          List<ServerVersionPackage.File> files);

    void ensureDirectories(long instanceId, List<ServerVersionPackage.File> files);

    void ensureStopped(long instanceId);

    void write(long instanceId, ServerVersionPackage.File file,
               ServerVersionExecutionObserver observer) throws Exception;

    void start(long instanceId);

    boolean applyStartupScriptFix(StartupScriptFix fix);

    record StartupScriptFix(
            long instanceId,
            boolean required,
            String path,
            String repairedContent) {
    }
}
