package com.gameplatform.plugin.dnftw.serverversion;

import java.util.List;

public record ServerVersionExecutionPlan(
        List<Write> writes,
        boolean requiresStop,
        boolean requiresRestart,
        boolean checksStartupScript) {

    public ServerVersionExecutionPlan {
        writes = writes == null ? List.of() : List.copyOf(writes);
    }

    public record Write(ServerVersionCategory category, String targetPath, int mode) {
    }
}
