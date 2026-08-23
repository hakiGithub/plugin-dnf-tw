package com.gameplatform.plugin.dnftw.task;

import com.gameplatform.plugin.dnftw.gamedb.DbConnection;
import com.gameplatform.plugin.dnftw.pvf.PvfDictionaryService;
import com.gameplatform.plugin.dnftw.service.DbConnectionResolver;
import com.gameplatform.plugin.task.TaskContext;
import com.gameplatform.plugin.task.TaskHandler;
import com.gameplatform.plugin.task.TaskPayload;
import com.gameplatform.plugin.task.TaskResult;
import com.gameplatform.plugin.task.TaskSubmitContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.io.File;
import java.util.Map;

/**
 * PVF 字典导入任务（ADR-0009）。payload：{localPath}（上传/下载到平台本地的 Script.pvf）
 * + {instanceId|profileId} 指定目标连接源。导入完成删除临时文件。
 */
@Component
@RequiredArgsConstructor
public class PvfImportTaskHandler implements TaskHandler {

    private final DbConnectionResolver connectionResolver;
    private final PvfDictionaryService dictionaryService;

    @Override
    public String getType() {
        return "pvfImport";
    }

    @Override
    public String getDisplayName() {
        return "PVF 字典导入";
    }

    @Override
    public boolean isRetryable() {
        return true;
    }

    @Override
    public int getMaxRetryCount() {
        return 1;
    }

    @Override
    public long getDefaultTimeoutMs() {
        return 30 * 60 * 1000L;
    }

    @Override
    public void onSubmit(TaskSubmitContext ctx) {
        String path = ctx.getPayload().getString("localPath");
        if (path == null || path.isBlank() || !new File(path).isFile()) {
            throw new IllegalArgumentException("payload 缺少有效的 localPath（Script.pvf 本地路径）");
        }
    }

    @Override
    public TaskResult execute(TaskContext ctx, TaskPayload payload) throws Exception {
        Long instanceId = payload.getLong("instanceId");
        String profileId = payload.getString("profileId", null);
        String localPath = payload.getString("localPath");

        DbConnection conn = connectionResolver.resolve(instanceId, profileId);
        ctx.reportProgress(1, "开始解析 Script.pvf（" + new File(localPath).length() / 1024 / 1024 + " MB）");
        try {
            Map<String, Integer> counts = dictionaryService.importAll(conn, localPath,
                    p -> {
                        if (ctx.isCancelled()) {
                            throw new RuntimeException("任务已取消");
                        }
                        ctx.reportProgress(p, "导入进度 " + p + "%");
                    });
            ctx.reportProgress(100, "导入完成");
            return TaskResult.success(Map.of("counts", counts, "sourceKey", conn.sourceKey()));
        } finally {
            new File(localPath).delete();
        }
    }

    @Override
    public String getResultSummary(TaskResult result) {
        if (result.isSuccess() && result.getData().get("counts") instanceof Map<?, ?> counts) {
            return "字典导入完成：" + counts;
        }
        return result.getMessage();
    }
}
