package com.gameplatform.plugin.dnftw.serverversion;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Path;

@Service
@RequiredArgsConstructor
public class ServerVersionService {

    private final ServerVersionConfigService configService;
    private final ServerVersionPackageReader packageReader;
    private final ServerVersionExecutionPlanner planner;
    private final ServerVersionCoordinator coordinator;
    private final ServerVersionHistoryService historyService;

    public ServerVersionPackage inspect(long instanceId, Path archive, String archiveName) throws IOException {
        ServerVersionConfigSpec config = configService.get(instanceId);
        return ServerVersionPathMapper.map(
                readerFor(config).read(archive, archiveName), config.toPaths());
    }

    public Inspection inspect(long instanceId, Path archive, String archiveName,
                              String modeCommandTemplate) throws IOException {
        ServerVersionConfigSpec config = configService.get(instanceId);
        ServerVersionPackage pkg = ServerVersionPathMapper.map(
                readerFor(config).read(archive, archiveName), config.toPaths());
        return new Inspection(pkg, planner.plan(pkg), modeCommandTemplate != null
                && !modeCommandTemplate.isBlank());
    }

    public ServerVersionExecutionPlan execute(long instanceId, Path archive, String archiveName,
                                              String taskId, String operator, String clientIp,
                                              ServerVersionExecutionObserver progress) throws IOException {
        try (ServerVersionPackage pkg = inspect(instanceId, archive, archiveName)) {
            ServerVersionHistorySpec history = historyService.start(
                    instanceId, taskId, archiveName, Sha256.hex(archive), operator, clientIp);
            history.setPackageName(pkg.manifest().name());
            history.setPackageVersion(pkg.manifest().version());
            pkg.files().forEach(file -> {
                ServerVersionHistorySpec.FileResult result = new ServerVersionHistorySpec.FileResult();
                result.setCategory(file.category().name());
                result.setTargetPath(file.targetPath());
                result.setSha256(file.sha256());
                result.setStatus("PENDING");
                history.getFiles().add(result);
            });
            try {
                ServerVersionExecutionPlan plan = coordinator.execute(
                        instanceId, pkg, historyObserver(history, progress));
                history.setStatus("SUCCEEDED");
                historyService.finish(history, "SUCCEEDED", null);
                return plan;
            } catch (Exception e) {
                history.getFiles().stream()
                        .filter(result -> "WRITING".equals(result.getStatus()))
                        .forEach(result -> {
                            result.setStatus("FAILED");
                            result.setMessage(e.getMessage());
                        });
                history.setStatus("FAILED");
                history.setError(e.getMessage());
                historyService.finish(history, "FAILED", e.getMessage());
                if (e instanceof IOException ioException) {
                    throw ioException;
                }
                if (e instanceof RuntimeException runtimeException) {
                    throw runtimeException;
                }
                throw new IllegalStateException(e.getMessage(), e);
            }
        }
    }

    public ServerVersionConfigSpec config(long instanceId) {
        return configService.get(instanceId);
    }

    public ServerVersionConfigSpec saveConfig(ServerVersionConfigSpec spec) {
        validatePaths(spec.toPaths());
        return configService.save(spec);
    }

    public ServerVersionPackageReader readerFor(ServerVersionConfigSpec config) {
        return new ServerVersionPackageReader(new ServerVersionPackageReader.Limits(
                positive(config.getMaxEntries(), 5000),
                positive(config.getMaxEntryBytes(), 512L * 1024 * 1024),
                positive(config.getMaxTotalBytes(), 2L * 1024 * 1024 * 1024)));
    }

    private static int positive(Integer value, int fallback) {
        return value == null || value <= 0 ? fallback : value;
    }

    private static long positive(Long value, long fallback) {
        return value == null || value <= 0 ? fallback : value;
    }

    private static void validatePaths(ServerVersionPaths paths) {
        for (String path : new String[]{
                paths.pvf(), paths.gameBinary(), paths.dp2Directory(), paths.startupScript(),
                paths.privateKey(), paths.publicKey()}) {
            if (path == null || path.isBlank() || path.startsWith("/")
                    || path.contains("..") || path.contains("\\")
                    || path.contains("\n") || path.contains("\r")) {
                throw new IllegalArgumentException("非法实例文件路径: " + path);
            }
        }
    }

    private static ServerVersionExecutionObserver historyObserver(
            ServerVersionHistorySpec history, ServerVersionExecutionObserver delegate) {
        return new ServerVersionExecutionObserver() {
            @Override
            public void beforeFile(ServerVersionPackage.File file) throws Exception {
                delegate.beforeFile(file);
                result(history, file).setStatus("WRITING");
            }

            @Override
            public void afterFile(ServerVersionPackage.File file) throws Exception {
                delegate.afterFile(file);
                result(history, file).setStatus("WRITTEN");
            }

            @Override
            public void startupScriptChecked(boolean repaired) {
                delegate.startupScriptChecked(repaired);
                history.setStartupScriptRepaired(repaired);
            }

            @Override
            public void instanceStopped() {
                delegate.instanceStopped();
                history.setStopped(Boolean.TRUE);
            }

            @Override
            public void instanceStarted() {
                delegate.instanceStarted();
                history.setRestarted(Boolean.TRUE);
            }
        };
    }

    private static ServerVersionHistorySpec.FileResult result(
            ServerVersionHistorySpec history, ServerVersionPackage.File file) {
        return history.getFiles().stream()
                .filter(result -> result.getTargetPath().equals(file.targetPath()))
                .findFirst()
                .orElseThrow();
    }

    public record Inspection(ServerVersionPackage pkg,
                             ServerVersionExecutionPlan plan,
                             boolean modeCommandConfigured) {
    }
}
