package com.gameplatform.plugin.dnftw.serverversion;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

@Component
public class ServerVersionExecutionPlanner {

    private static final Set<ServerVersionCategory> RUNTIME_CATEGORIES = Set.of(
            ServerVersionCategory.PVF,
            ServerVersionCategory.GAME_BINARY,
            ServerVersionCategory.DP2,
            ServerVersionCategory.STARTUP_SCRIPT,
            ServerVersionCategory.PRIVATE_KEY,
            ServerVersionCategory.PUBLIC_KEY);

    public ServerVersionExecutionPlan plan(ServerVersionPackage pkg) {
        Set<ServerVersionCategory> categories = pkg.files().stream()
                .map(ServerVersionPackage.File::category)
                .collect(Collectors.toSet());
        if (categories.isEmpty()) {
            throw new IllegalArgumentException("版本包没有可执行文件");
        }
        boolean runtimeChange = categories.stream().anyMatch(RUNTIME_CATEGORIES::contains);
        boolean checksStartupScript = categories.contains(ServerVersionCategory.DP2)
                || categories.contains(ServerVersionCategory.STARTUP_SCRIPT);
        List<ServerVersionExecutionPlan.Write> writes = pkg.files().stream()
                .map(file -> new ServerVersionExecutionPlan.Write(
                        file.category(), file.targetPath(), file.mode()))
                .toList();
        return new ServerVersionExecutionPlan(
                writes,
                runtimeChange,
                runtimeChange,
                checksStartupScript);
    }
}
