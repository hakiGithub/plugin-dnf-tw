package com.gameplatform.plugin.dnftw.serverversion;

import com.gameplatform.plugin.service.InstanceFileService;
import com.gameplatform.plugin.service.InstanceQueryService;
import com.gameplatform.plugin.service.FileTransferProgressCallback;
import com.gameplatform.vo.InstanceVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

@Slf4j
@Service
@RequiredArgsConstructor
public class ServerVersionPlatformGateway implements ServerVersionInstanceGateway {

    static final int STATUS_STOPPED = 0;

    private final InstanceQueryService instanceQueryService;
    private final InstanceFileService instanceFileService;
    private final ServerVersionConfigService configService;

    @Override
    public void ensureStopped(long instanceId) {
        InstanceVO current = requireInstance(instanceId);
        if (isStopped(current)) {
            return;
        }
        boolean stopped = instanceQueryService.stopInstance(instanceId);
        if (!stopped) {
            throw new IllegalStateException("实例停止失败: " + instanceId);
        }
        InstanceVO afterStop = instanceQueryService.getInstanceById(instanceId);
        if (!isStopped(afterStop)) {
            throw new IllegalStateException("无法确认实例已停止: " + instanceId);
        }
    }

    @Override
    public void ensureDirectories(long instanceId, List<ServerVersionPackage.File> files) {
        files.stream()
                .map(ServerVersionPackage.File::targetPath)
                .map(ServerVersionPlatformGateway::parentDirectory)
                .filter(Objects::nonNull)
                .distinct()
                .forEach(directory -> {
                    if (!instanceFileService.exists(instanceId, directory)) {
                        instanceFileService.createDirectory(instanceId, directory);
                    }
                });
    }

    @Override
    public void write(long instanceId, ServerVersionPackage.File file,
                      ServerVersionExecutionObserver observer) {
        instanceFileService.uploadLocalFile(
                instanceId, file.targetPath(), file.content().toString(),
                file.mode(),
                cancellationAware(observer));
        String actual = instanceFileService.computeDigest(
                instanceId, file.targetPath(), "SHA-256");
        if (!file.sha256().equalsIgnoreCase(actual)) {
            throw new IllegalStateException("写入后 SHA-256 校验失败: " + file.targetPath());
        }
        log.info("[server-version] instance={} wrote {} ({} bytes, mode {})",
                instanceId, file.targetPath(), contentSize(file),
                Integer.toOctalString(file.mode()));
    }

    @Override
    public void start(long instanceId) {
        boolean started = instanceQueryService.startInstance(instanceId);
        if (!started) {
            throw new IllegalStateException("实例启动失败: " + instanceId);
        }
        InstanceVO status = instanceQueryService.getInstanceStatus(instanceId);
        if (status == null || status.getRunStatus() == null) {
            throw new IllegalStateException("无法确认实例启动状态: " + instanceId);
        }
        log.info("[server-version] instance={} start returned runStatus={}",
                instanceId, status.getRunStatus());
    }

    @Override
    public StartupScriptFix prepareStartupScript(long instanceId,
                                                 List<ServerVersionPackage.File> files) {
        String path = paths(instanceId).startupScript();
        String candidate = files.stream()
                .filter(file -> file.category() == ServerVersionCategory.STARTUP_SCRIPT)
                .findFirst()
                .map(file -> readText(file.content()))
                .orElseGet(() -> instanceFileService.readTextFile(instanceId, path));
        if (ServerVersionStartupScript.isCorrect(candidate)) {
            return new StartupScriptFix(instanceId, false, path, null);
        }
        String repaired = ServerVersionStartupScript.repair(candidate);
        return new StartupScriptFix(instanceId, true, path, repaired);
    }

    @Override
    public boolean applyStartupScriptFix(StartupScriptFix fix) {
        if (!fix.required()) {
            return false;
        }
        long instanceId = fix.instanceId();
        String path = fix.path();
        String repaired = fix.repairedContent();
        Path content = tempStartupScript(repaired);
        try {
            instanceFileService.uploadLocalFile(instanceId, path, content.toString(), 0755, null);
        } finally {
            deleteTempStartupScript(content);
        }
        String expected = Sha256.hex(repaired.getBytes(StandardCharsets.UTF_8));
        String actual = instanceFileService.computeDigest(instanceId, path, "SHA-256");
        if (!expected.equalsIgnoreCase(actual)) {
            throw new IllegalStateException("启动脚本修复后 SHA-256 校验失败: " + path);
        }
        log.info("[server-version] instance={} repaired {}", instanceId, path);
        return true;
    }

    private InstanceVO requireInstance(long instanceId) {
        InstanceVO instance = instanceQueryService.getInstanceById(instanceId);
        if (instance == null) {
            throw new IllegalStateException("实例不存在: " + instanceId);
        }
        return instance;
    }

    private static boolean isStopped(InstanceVO instance) {
        return instance.getRunStatus() != null && instance.getRunStatus() == STATUS_STOPPED;
    }

    private static String parentDirectory(String targetPath) {
        int slash = targetPath.lastIndexOf('/');
        return slash > 0 ? targetPath.substring(0, slash) : null;
    }

    private ServerVersionPaths paths(long instanceId) {
        return configService.get(instanceId).toPaths();
    }

    private static long contentSize(ServerVersionPackage.File file) {
        try {
            return Files.size(file.content());
        } catch (IOException e) {
            throw new UncheckedIOException("读取版本文件大小失败: " + file.content(), e);
        }
    }

    private static String readText(Path path) {
        try {
            return Files.readString(path, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("读取版本文件失败: " + path, e);
        }
    }

    private static Path tempStartupScript(String content) {
        try {
            Path path = Files.createTempFile("server-version-startup-", ".sh");
            Files.writeString(path, content, StandardCharsets.UTF_8);
            return path;
        } catch (IOException e) {
            throw new UncheckedIOException("创建启动脚本临时文件失败", e);
        }
    }

    private static void deleteTempStartupScript(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException e) {
            log.warn("[server-version] failed to delete temporary startup script {}", path, e);
        }
    }

    private static FileTransferProgressCallback cancellationAware(
            ServerVersionExecutionObserver observer) {
        return new FileTransferProgressCallback() {
            @Override
            public void onStart(long totalBytes) {
            }

            @Override
            public void onProgress(long bytesTransferred, long totalBytes) {
                try {
                    observer.transferProgress(bytesTransferred, totalBytes);
                } catch (Exception e) {
                    throw new IllegalStateException(e.getMessage(), e);
                }
            }

            @Override
            public void onComplete() {
            }

            @Override
            public void onError(Throwable error) {
            }
        };
    }
}
