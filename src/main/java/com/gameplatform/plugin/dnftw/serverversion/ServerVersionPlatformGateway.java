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
import java.nio.file.Files;
import java.nio.file.Path;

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
        InstanceVO afterStop = instanceQueryService.getInstanceStatus(instanceId);
        if (!isStopped(afterStop)) {
            throw new IllegalStateException("无法确认实例已停止: " + instanceId);
        }
    }

    @Override
    public void write(long instanceId, ServerVersionPackage.File file,
                      ServerVersionExecutionObserver observer) {
        if (file.category() == ServerVersionCategory.DP2) {
            ensureDirectory(instanceId, file.targetPath());
        }
        instanceFileService.uploadLocalFile(
                instanceId, file.targetPath(), file.content().toString(),
                cancellationAware(observer));
        applyModeIfConfigured(instanceId, file.targetPath(), file.mode());
        String actual = instanceFileService.computeDigest(
                instanceId, file.targetPath(), "SHA-256");
        if (!file.sha256().equalsIgnoreCase(actual)) {
            throw new IllegalStateException("写入后 SHA-256 校验失败: " + file.targetPath());
        }
        log.info("[server-version] instance={} wrote {} ({} bytes, mode {})",
                instanceId, file.targetPath(), fileSize(file.content()),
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
    public boolean ensureStartupScript(long instanceId) {
        String path = paths(instanceId).startupScript();
        String current = instanceFileService.readTextFile(instanceId, path);
        if (ServerVersionStartupScript.isCorrect(current)) {
            return false;
        }
        String repaired = ServerVersionStartupScript.repair(current);
        instanceFileService.writeTextFile(instanceId, path, repaired);
        applyModeIfConfigured(instanceId, path, 0755);
        String expected = Sha256.hex(repaired.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        String actual = instanceFileService.computeDigest(instanceId, path, "SHA-256");
        if (!expected.equalsIgnoreCase(actual)) {
            throw new IllegalStateException("启动脚本修复后 SHA-256 校验失败: " + path);
        }
        log.info("[server-version] instance={} repaired {}", instanceId, path);
        return true;
    }

    private InstanceVO requireInstance(long instanceId) {
        InstanceVO instance = instanceQueryService.getInstanceStatus(instanceId);
        if (instance == null) {
            throw new IllegalStateException("实例不存在: " + instanceId);
        }
        return instance;
    }

    private static boolean isStopped(InstanceVO instance) {
        return instance.getRunStatus() != null && instance.getRunStatus() == STATUS_STOPPED;
    }

    private void ensureDirectory(long instanceId, String targetPath) {
        int slash = targetPath.lastIndexOf('/');
        if (slash > 0) {
            String directory = targetPath.substring(0, slash);
            if (!instanceFileService.exists(instanceId, directory)) {
                instanceFileService.createDirectory(instanceId, directory);
            }
        }
    }

    private void applyModeIfConfigured(long instanceId, String targetPath, int mode) {
        String command = paths(instanceId).modeCommand(targetPath, Integer.toOctalString(mode));
        if (command == null || command.isBlank()) {
            log.warn("[server-version] no mode command configured for {}", targetPath);
            return;
        }
        String result = instanceQueryService.executeCommand(instanceId, command);
        if (result != null && result.contains("错误:")) {
            throw new IllegalStateException("设置文件权限失败: " + targetPath + " " + result);
        }
    }

    private ServerVersionPaths paths(long instanceId) {
        return configService.get(instanceId).toPaths();
    }

    private static long fileSize(Path path) {
        try {
            return Files.size(path);
        } catch (IOException e) {
            throw new UncheckedIOException("读取版本文件大小失败: " + path, e);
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
