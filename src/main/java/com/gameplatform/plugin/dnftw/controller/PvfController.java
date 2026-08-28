package com.gameplatform.plugin.dnftw.controller;

import com.gameplatform.common.result.Result;
import com.gameplatform.plugin.dnftw.auction.AuctionService;
import com.gameplatform.plugin.dnftw.gamedb.DbConnection;
import com.gameplatform.plugin.dnftw.pvf.PvfDictionaryService;
import com.gameplatform.plugin.dnftw.service.DbConnectionResolver;
import com.gameplatform.plugin.task.TaskService;
import com.gameplatform.plugin.task.TaskSubmitRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.util.List;
import java.util.Map;

/**
 * PVF 字典管理（ADR-0009）：状态/物品与任务搜索/导入（实例自动拉取或手动上传，走任务中心异步）。
 */
@Slf4j
@RestController
@RequestMapping("/api/plugin/dnf_tw")
@RequiredArgsConstructor
public class PvfController {

    private final PvfDictionaryService dictionaryService;
    private final DbConnectionResolver connectionResolver;
    private final AuctionService auctionService;   // 复用 fetchPvf
    private final TaskService taskService;

    @GetMapping({"/instances/{instanceId}/pvf/status", "/profiles/{profileId}/pvf/status"})
    public Result<Map<String, Object>> status(@PathVariable(required = false) Long instanceId,
                                              @PathVariable(required = false) String profileId) {
        DbConnection conn = connectionResolver.resolve(instanceId, profileId);
        return Result.success(dictionaryService.status(conn));
    }

    /** 物品搜索（装备+道具合并；邮件/拍卖行选择器共用） */
    @GetMapping({"/instances/{instanceId}/pvf/items", "/profiles/{profileId}/pvf/items"})
    public Result<List<PvfDictionaryService.DictItem>> items(@PathVariable(required = false) Long instanceId,
                                                             @PathVariable(required = false) String profileId,
                                                             @RequestParam(required = false) String keyword,
                                                             @RequestParam(defaultValue = "20") int limit) {
        DbConnection conn = connectionResolver.resolve(instanceId, profileId);
        return Result.success(dictionaryService.searchItems(conn, keyword, Math.min(limit, 100)));
    }

    /** 物品字典分页（字典管理页）：kind=equipment|stackable，keyword 按名称/ID 过滤 */
    @GetMapping({"/instances/{instanceId}/pvf/items/page", "/profiles/{profileId}/pvf/items/page"})
    public Result<PvfDictionaryService.DictItemPage> itemsPage(@PathVariable(required = false) Long instanceId,
                                                               @PathVariable(required = false) String profileId,
                                                               @RequestParam(required = false) String keyword,
                                                               @RequestParam(required = false) String kind,
                                                               @RequestParam(defaultValue = "1") int page,
                                                               @RequestParam(defaultValue = "20") int size) {
        DbConnection conn = connectionResolver.resolve(instanceId, profileId);
        return Result.success(dictionaryService.pageItems(conn, keyword, kind,
                Math.max(1, page), Math.min(Math.max(1, size), 100)));
    }

    @GetMapping({"/instances/{instanceId}/pvf/quests", "/profiles/{profileId}/pvf/quests"})
    public Result<Map<String, Object>> quests(@PathVariable(required = false) Long instanceId,
                                              @PathVariable(required = false) String profileId,
                                              @RequestParam(required = false) String keyword,
                                              @RequestParam(defaultValue = "20") int limit) {
        DbConnection conn = connectionResolver.resolve(instanceId, profileId);
        return Result.success(dictionaryService.searchQuests(conn, keyword, Math.min(limit, 100)));
    }

    /** 实例源：自动从实例 ./data 拉取 Script.pvf 并提交导入任务 */
    @PostMapping("/instances/{instanceId}/pvf/import")
    public Result<Map<String, Object>> importFromInstance(@PathVariable Long instanceId) {
        String localPath = auctionService.fetchPvf(instanceId, msg -> log.info("[pvf] {}", msg));
        String taskId = submit(instanceId, null, localPath);
        return Result.success(Map.of("taskId", taskId));
    }

    /** 任意源：手动上传 Script.pvf 导入 */
    @PostMapping({"/instances/{instanceId}/pvf/upload", "/profiles/{profileId}/pvf/upload"})
    public Result<Map<String, Object>> upload(@PathVariable(required = false) Long instanceId,
                                              @PathVariable(required = false) String profileId,
                                              @RequestParam("file") MultipartFile file) throws java.io.IOException {
        if (file.isEmpty()) {
            return Result.fail("文件为空");
        }
        File tmp = File.createTempFile("dnf-tw-upload-", ".pvf");
        tmp.deleteOnExit();
        file.transferTo(tmp);
        String taskId = submit(instanceId, profileId, tmp.getAbsolutePath());
        return Result.success(Map.of("taskId", taskId));
    }

    /** source 必填（与 l4d2 一致）：宿主按 (source, taskType) 定位 Handler */
    private static final String SOURCE = "DNF_TW";

    private String submit(Long instanceId, String profileId, String localPath) {
        Map<String, Object> payload = new java.util.HashMap<>();
        payload.put("localPath", localPath);
        if (instanceId != null) {
            payload.put("instanceId", instanceId);
        } else {
            payload.put("profileId", profileId);
        }
        TaskSubmitRequest request = TaskSubmitRequest.builder()
                .taskType("pvfImport")
                .source(SOURCE)
                .scopeType(instanceId != null ? "INSTANCE" : "GLOBAL")
                .scopeKey(instanceId != null ? String.valueOf(instanceId) : null)
                .payload(payload)
                .build();
        return taskService.submit(request);
    }
}
