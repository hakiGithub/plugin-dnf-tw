package com.gameplatform.plugin.dnftw.serverversion;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThat;

class ServerVersionCoordinatorTest {

    @Test
    void stopFailurePreventsEveryWriteAndStart() throws Exception {
        RecordingGateway gateway = new RecordingGateway();
        gateway.stopSucceeds = false;
        gateway.events.clear();
        ServerVersionCoordinator coordinator = new ServerVersionCoordinator(
                gateway, new ServerVersionExecutionPlanner());
        ServerVersionPackage pkg = new ServerVersionPackage(
                "test.zip",
                new ServerVersionManifest(1, "test", "1", List.of()),
                List.of(new ServerVersionPackage.File(
                        ServerVersionCategory.PVF, "pvf/Script.pvf", "Script.pvf", "hash",
                        tempFile("x"), 0644)));

        assertThatThrownBy(() -> coordinator.execute(7L, pkg))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("停止");
        assertThat(gateway.events).containsExactly("directories:7", "stop:7");
    }

    @Test
    void explicitStartupScriptIsWrittenBeforeAutomaticRepair() throws Exception {
        RecordingGateway gateway = new RecordingGateway();
        gateway.events.clear();
        ServerVersionCoordinator coordinator = new ServerVersionCoordinator(
                gateway, new ServerVersionExecutionPlanner());
        ServerVersionPackage pkg = new ServerVersionPackage(
                "test.zip",
                new ServerVersionManifest(1, "test", "1", List.of()),
                List.of(
                        new ServerVersionPackage.File(
                                ServerVersionCategory.STARTUP_SCRIPT, "scripts/start_game.sh",
                                "run/start_game.sh", "hash", tempFile("x"), 0755),
                        new ServerVersionPackage.File(
                                ServerVersionCategory.PVF, "pvf/Script.pvf",
                                "Script.pvf", "hash", tempFile("x"), 0644)));

        coordinator.execute(7L, pkg);

        assertThat(gateway.events).containsExactly(
                "script-prepare:7",
                "directories:7",
                "stop:7",
                "write:run/start_game.sh",
                "script-check:7",
                "write:Script.pvf",
                "start:7");
    }

    @Test
    void dp2PackagePreparesStartupScriptBeforeStoppingContainer() throws Exception {
        RecordingGateway gateway = new RecordingGateway();
        gateway.events.clear();
        ServerVersionCoordinator coordinator = new ServerVersionCoordinator(
                gateway, new ServerVersionExecutionPlanner());
        ServerVersionPackage pkg = new ServerVersionPackage(
                "test.zip",
                new ServerVersionManifest(1, "test", "1", List.of()),
                List.of(new ServerVersionPackage.File(
                        ServerVersionCategory.DP2, "dp/e2e-marker.so",
                        "dp/e2e-marker.so", "hash", tempFile("x"), 0755)));

        coordinator.execute(7L, pkg);

        assertThat(gateway.events).containsExactly(
                "script-prepare:7",
                "directories:7",
                "stop:7",
                "script-check:7",
                "write:dp/e2e-marker.so",
                "start:7");
    }

    @Test
    void writeFailureStopsFurtherWritesAndDoesNotStart() throws Exception {
        RecordingGateway gateway = new RecordingGateway();
        gateway.events.clear();
        gateway.failWrite = "Script.pvf";
        ServerVersionCoordinator coordinator = new ServerVersionCoordinator(
                gateway, new ServerVersionExecutionPlanner());
        ServerVersionPackage pkg = new ServerVersionPackage(
                "test.zip",
                new ServerVersionManifest(1, "test", "1", List.of()),
                List.of(
                        new ServerVersionPackage.File(
                                ServerVersionCategory.PVF, "pvf/Script.pvf",
                                "Script.pvf", "hash", tempFile("x"), 0644),
                        new ServerVersionPackage.File(
                                ServerVersionCategory.GAME_BINARY, "game/df_game_r",
                                "df_game_r", "hash", tempFile("x"), 0755)));

        assertThatThrownBy(() -> coordinator.execute(7L, pkg))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("写入");

        assertThat(gateway.events).containsExactly(
                "directories:7", "stop:7", "write:Script.pvf");
    }

    @Test
    void cancellationAtFileBoundaryStopsRemainingFiles() throws Exception {
        RecordingGateway gateway = new RecordingGateway();
        gateway.events.clear();
        ServerVersionCoordinator coordinator = new ServerVersionCoordinator(
                gateway, new ServerVersionExecutionPlanner());
        ServerVersionPackage pkg = new ServerVersionPackage(
                "test.zip",
                new ServerVersionManifest(1, "test", "1", List.of()),
                List.of(
                        new ServerVersionPackage.File(
                                ServerVersionCategory.PVF, "pvf/Script.pvf",
                                "Script.pvf", "hash", tempFile("x"), 0644),
                        new ServerVersionPackage.File(
                                ServerVersionCategory.GAME_BINARY, "game/df_game_r",
                                "df_game_r", "hash", tempFile("x"), 0755)));
        boolean[] cancelled = {false};

        assertThatThrownBy(() -> coordinator.execute(7L, pkg,
                new ServerVersionExecutionObserver() {
                    @Override
                    public void beforeFile(ServerVersionPackage.File file) {
                        if (cancelled[0]) {
                            throw new CancellationException("任务已取消");
                        }
                    }

                    @Override
                    public void afterFile(ServerVersionPackage.File file) {
                        cancelled[0] = true;
                    }
                }))
                .isInstanceOf(CancellationException.class);

        assertThat(gateway.events).containsExactly(
                "directories:7", "stop:7", "write:Script.pvf");
    }

    private static Path tempFile(String content) throws Exception {
        Path file = Files.createTempFile("server-version-test-", ".bin");
        Files.writeString(file, content);
        file.toFile().deleteOnExit();
        return file;
    }

    private static class RecordingGateway implements ServerVersionInstanceGateway {
        private final List<String> events = new ArrayList<>();
        private boolean stopSucceeds = true;
        private String failWrite;

        @Override
        public StartupScriptFix prepareStartupScript(
                long instanceId, List<ServerVersionPackage.File> files) {
            events.add("script-prepare:" + instanceId);
            return new StartupScriptFix(instanceId, false, "run/start_game.sh", null);
        }

        @Override
        public void ensureDirectories(long instanceId, List<ServerVersionPackage.File> files) {
            events.add("directories:" + instanceId);
        }

        @Override
        public void ensureStopped(long instanceId) {
            events.add("stop:" + instanceId);
            if (!stopSucceeds) {
                throw new IllegalStateException("实例停止失败");
            }
        }

        @Override
        public void write(long instanceId, ServerVersionPackage.File file,
                          ServerVersionExecutionObserver observer) {
            events.add("write:" + file.targetPath());
            if (file.targetPath().equals(failWrite)) {
                throw new IllegalStateException("写入失败");
            }
        }

        @Override
        public void start(long instanceId) {
            events.add("start:" + instanceId);
        }

        @Override
        public boolean applyStartupScriptFix(StartupScriptFix fix) {
            events.add("script-check:" + fix.instanceId());
            return false;
        }
    }
}
