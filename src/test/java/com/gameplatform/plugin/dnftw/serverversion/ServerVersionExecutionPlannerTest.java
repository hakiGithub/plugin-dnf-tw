package com.gameplatform.plugin.dnftw.serverversion;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ServerVersionExecutionPlannerTest {

    @Test
    void pvfOnlyPlanStopsWritesRestartsAndDoesNotCheckStartupScript() {
        ServerVersionPackage pkg = packageWith(
                file(ServerVersionCategory.PVF, "Script.pvf"));

        ServerVersionExecutionPlan plan = new ServerVersionExecutionPlanner().plan(pkg);

        assertThat(plan.requiresStop()).isTrue();
        assertThat(plan.requiresRestart()).isTrue();
        assertThat(plan.checksStartupScript()).isFalse();
        assertThat(plan.writes()).extracting(ServerVersionExecutionPlan.Write::targetPath)
                .containsExactly("Script.pvf");
    }

    @Test
    void dp2PlanChecksAndRepairsStartupScript() {
        ServerVersionPackage pkg = packageWith(
                file(ServerVersionCategory.DP2, "dp/libdp2pre.so"));

        ServerVersionExecutionPlan plan = new ServerVersionExecutionPlanner().plan(pkg);

        assertThat(plan.checksStartupScript()).isTrue();
        assertThat(plan.requiresRestart()).isTrue();
    }

    @Test
    void explicitStartupScriptOverridesAutomaticRepairButStillChecksIt() {
        ServerVersionPackage pkg = packageWith(
                file(ServerVersionCategory.STARTUP_SCRIPT, "run/start_game.sh"));

        ServerVersionExecutionPlan plan = new ServerVersionExecutionPlanner().plan(pkg);

        assertThat(plan.checksStartupScript()).isTrue();
        assertThat(plan.writes()).extracting(ServerVersionExecutionPlan.Write::targetPath)
                .containsExactly("run/start_game.sh");
    }

    @Test
    void keyOnlyPackageStillNeedsRestartButNotStartupScriptCheck() {
        ServerVersionPackage pkg = packageWith(
                file(ServerVersionCategory.PRIVATE_KEY, "privatekey.pem"));

        ServerVersionExecutionPlan plan = new ServerVersionExecutionPlanner().plan(pkg);

        assertThat(plan.requiresStop()).isTrue();
        assertThat(plan.requiresRestart()).isTrue();
        assertThat(plan.checksStartupScript()).isFalse();
    }

    private static ServerVersionPackage packageWith(ServerVersionPackage.File... files) {
        return new ServerVersionPackage(
                "test.zip",
                new ServerVersionManifest(1, "test", "1", List.of()),
                List.of(files));
    }

    private static ServerVersionPackage.File file(ServerVersionCategory category, String target) {
        return new ServerVersionPackage.File(
                category, target, target, "hash",
                tempFile("x"), category.defaultMode());
    }

    private static java.nio.file.Path tempFile(String content) {
        try {
            java.nio.file.Path file = Files.createTempFile("server-version-test-", ".bin");
            Files.writeString(file, content);
            file.toFile().deleteOnExit();
            return file;
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
