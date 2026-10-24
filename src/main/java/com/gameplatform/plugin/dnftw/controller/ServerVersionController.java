package com.gameplatform.plugin.dnftw.controller;

import com.gameplatform.common.result.Result;
import com.gameplatform.plugin.dnftw.serverversion.ServerVersionConfigSpec;
import com.gameplatform.plugin.dnftw.serverversion.ServerVersionHistoryService;
import com.gameplatform.plugin.dnftw.serverversion.ServerVersionHistorySpec;
import com.gameplatform.plugin.dnftw.serverversion.ServerVersionPackage;
import com.gameplatform.plugin.dnftw.serverversion.ServerVersionService;
import com.gameplatform.plugin.task.TaskService;
import com.gameplatform.plugin.task.TaskSubmitRequest;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/plugin/dnf_tw/instances/{instanceId}/server-version")
@RequiredArgsConstructor
public class ServerVersionController {

    private static final String SOURCE = "DNF_TW";

    private final ServerVersionService serverVersionService;
    private final ServerVersionHistoryService historyService;
    private final TaskService taskService;

    @GetMapping("/config")
    public Result<ServerVersionConfigSpec> config(@PathVariable Long instanceId) {
        return Result.success(serverVersionService.config(instanceId));
    }

    @PutMapping("/config")
    public Result<ServerVersionConfigSpec> saveConfig(@PathVariable Long instanceId,
                                                       @RequestBody ServerVersionConfigSpec spec) {
        spec.setInstanceId(instanceId);
        return Result.success(serverVersionService.saveConfig(spec));
    }

    @PostMapping("/inspect")
    public Result<Map<String, Object>> inspect(@PathVariable Long instanceId,
                                                @RequestParam("file") MultipartFile file) throws IOException {
        requireZip(file);
        ServerVersionConfigSpec config = serverVersionService.config(instanceId);
        File temp = saveTemp(file);
        try {
            ServerVersionService.Inspection inspection = serverVersionService.inspect(
                    instanceId, temp.toPath(), file.getOriginalFilename(),
                    config.getModeCommandTemplate());
            try (ServerVersionPackage pkg = inspection.pkg()) {
                Map<String, Object> result = new HashMap<>();
                result.put("name", pkg.manifest().name());
                result.put("version", pkg.manifest().version());
                result.put("checksStartupScript", inspection.plan().checksStartupScript());
                result.put("modeCommandConfigured", inspection.modeCommandConfigured());
                result.put("files", pkg.files().stream().map(f -> Map.of(
                        "category", f.category().name(),
                        "sourcePath", f.sourcePath(),
                        "targetPath", f.targetPath(),
                        "sha256", f.sha256())).toList());
                return Result.success(result);
            }
        } finally {
            Files.deleteIfExists(temp.toPath());
        }
    }

    @PostMapping("/apply")
    public Result<Map<String, Object>> apply(@PathVariable Long instanceId,
                                             @RequestParam("file") MultipartFile file,
                                             HttpServletRequest request) throws IOException {
        requireZip(file);
        File temp = saveTemp(file);
        try {
            try (ServerVersionPackage ignored = serverVersionService.inspect(
                    instanceId, temp.toPath(), file.getOriginalFilename())) {
                // Validate before the worker receives the temporary archive.
            }
            Map<String, Object> payload = new HashMap<>();
            payload.put("instanceId", instanceId);
            payload.put("localPath", temp.getAbsolutePath());
            payload.put("archiveName", file.getOriginalFilename());
            payload.put("operator", request != null ? request.getRemoteAddr() : "unknown");
            payload.put("clientIp", request != null ? request.getRemoteAddr() : "");
            String taskId = taskService.submit(TaskSubmitRequest.builder()
                    .taskType("serverVersionApply")
                    .source(SOURCE)
                    .scopeType("INSTANCE")
                    .scopeKey(String.valueOf(instanceId))
                    .payload(payload)
                    .build());
            return Result.success(Map.of("taskId", taskId));
        } catch (IOException | RuntimeException e) {
            Files.deleteIfExists(temp.toPath());
            throw e;
        }
    }

    @GetMapping("/history")
    public Result<List<ServerVersionHistorySpec>> history(@PathVariable Long instanceId) {
        return Result.success(historyService.list(instanceId));
    }

    private static File saveTemp(MultipartFile file) throws IOException {
        File temp = File.createTempFile("dnf-tw-version-upload-", ".zip");
        try {
            file.transferTo(temp);
            return temp;
        } catch (IOException | RuntimeException e) {
            Files.deleteIfExists(temp.toPath());
            throw e;
        }
    }

    private static void requireZip(MultipartFile file) {
        if (file.isEmpty()) {
            throw new IllegalArgumentException("版本包为空");
        }
        String name = file.getOriginalFilename();
        if (name == null || !name.toLowerCase(java.util.Locale.ROOT).endsWith(".zip")) {
            throw new IllegalArgumentException("版本包必须是 .zip 文件");
        }
    }
}
