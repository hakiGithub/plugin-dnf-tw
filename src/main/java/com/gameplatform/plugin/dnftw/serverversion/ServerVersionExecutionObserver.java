package com.gameplatform.plugin.dnftw.serverversion;

public interface ServerVersionExecutionObserver {

    void beforeFile(ServerVersionPackage.File file) throws Exception;

    void afterFile(ServerVersionPackage.File file) throws Exception;

    default void startupScriptChecked(boolean repaired) {
    }

    default void instanceStopped() {
    }

    default void instanceStarted() {
    }

    default void transferProgress(long bytesTransferred, long totalBytes) throws Exception {
    }
}
