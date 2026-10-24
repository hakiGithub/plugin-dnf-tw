package com.gameplatform.plugin.dnftw.serverversion;

public interface ServerVersionInstanceGateway {

    void ensureStopped(long instanceId);

    void write(long instanceId, ServerVersionPackage.File file,
               ServerVersionExecutionObserver observer) throws Exception;

    void start(long instanceId);

    boolean ensureStartupScript(long instanceId);
}
