package com.gameplatform.plugin.dnftw.task;

import com.gameplatform.plugin.dnftw.serverversion.ServerVersionExecutionPlan;
import com.gameplatform.plugin.dnftw.serverversion.ServerVersionExecutionObserver;
import com.gameplatform.plugin.dnftw.serverversion.ServerVersionPackage;
import com.gameplatform.plugin.dnftw.serverversion.ServerVersionService;
import com.gameplatform.plugin.task.TaskContext;
import com.gameplatform.plugin.task.TaskHandler;
import com.gameplatform.plugin.task.TaskPayload;
import com.gameplatform.plugin.task.TaskResult;
import com.gameplatform.plugin.task.TaskSubmitContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.io.File;
import java.nio.file.Files;
import java.util.Map;
import java.util.concurrent.CancellationException;

@Component
@RequiredArgsConstructor
public class ServerVersionApplyTaskHandler implements TaskHandler {

    private final ServerVersionService serverVersionService;

    @Override
    public String getType() {
        return "serverVersionApply";
    }

    @Override
    public String getDisplayName() {
        return "服务端版本替换";
    }

    @Override
    public boolean isRetryable() {
        return false;
    }

    @Override
    public int getMaxRetryCount() {
        return 0;
    }

    @Override
    public long getDefaultTimeoutMs() {
        return 30 * 60 * 1000L;
    }

    @Override
    public String getMutexKey(TaskPayload payload) {
        Long instanceId = payload.getLong("instanceId");
        return instanceId == null ? null : "serverVersion:" + instanceId;
    }

    @Override
    public void onSubmit(TaskSubmitContext ctx) {
        Long instanceId = ctx.getPayload().getLong("instanceId");
        String localPath = ctx.getPayload().getString("localPath");
        if (instanceId == null) {
            throw new IllegalArgumentException("版本替换仅支持实例源");
        }
        if (localPath == null || !new File(localPath).isFile()) {
            throw new IllegalArgumentException("版本包临时文件不存在");
        }
    }

    @Override
    public TaskResult execute(TaskContext ctx, TaskPayload payload) throws Exception {
        Long instanceId = payload.getLong("instanceId");
        String localPath = payload.getString("localPath");
        String archiveName = payload.getString("archiveName", "version.zip");
        try {
            if (ctx.isCancelled()) {
                return TaskResult.failure("任务已取消");
            }
            ctx.reportProgress(10, "开始校验版本包");
            if (ctx.isCancelled()) {
                return TaskResult.failure("任务已取消");
            }
            ctx.reportProgress(20, "停止实例并写入版本文件");
            ServerVersionExecutionPlan plan = serverVersionService.execute(
                    instanceId, new File(localPath).toPath(), archiveName, ctx.getTaskId(),
                    payload.getString("operator", "unknown"),
                    payload.getString("clientIp", ""),
                    new ServerVersionExecutionObserver() {
                        @Override
                        public void beforeFile(ServerVersionPackage.File file) {
                            if (ctx.isCancelled() || ctx.isTimeout()) {
                                throw new CancellationException("任务已取消");
                            }
                        }

                        @Override
                        public void afterFile(ServerVersionPackage.File file) {
                            ctx.reportProgress(80, "已写入 " + file.targetPath());
                        }

                        @Override
                        public void transferProgress(long bytesTransferred, long totalBytes) {
                            if (ctx.isCancelled() || ctx.isTimeout()) {
                                throw new CancellationException("任务已取消");
                            }
                        }
                    });
            ctx.reportProgress(100, "版本替换完成");
            return TaskResult.success(Map.of(
                    "instanceId", instanceId,
                    "written", plan.writes().size(),
                    "startupScriptChecked", plan.checksStartupScript()));
        } catch (CancellationException e) {
            return TaskResult.failure(e.getMessage());
        } finally {
            Files.deleteIfExists(new File(localPath).toPath());
        }
    }

    @Override
    public String getResultSummary(TaskResult result) {
        if (result.isSuccess()) {
            return "已写入 " + result.getData().get("written") + " 个版本文件";
        }
        return result.getMessage();
    }
}
