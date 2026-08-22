package com.gameplatform.plugin.dnftw.controller;

import com.gameplatform.common.result.Result;
import com.gameplatform.plugin.dnftw.extension.OperateLogResource;
import com.gameplatform.plugin.dnftw.extension.OperateLogSpec;
import com.gameplatform.plugin.dnftw.extension.RechargeLogResource;
import com.gameplatform.plugin.dnftw.extension.RechargeLogSpec;
import com.gameplatform.plugin.extension.ExtensionClient;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 日志查询：充值日志与操作日志（均为插件 ExtensionClient 资源，ADR-0002）。
 * 日志带连接源（sourceKey），可按实例/档案过滤（ADR-0003）；不传 sourceKey 查全部来源。
 */
@Slf4j
@RestController
@RequestMapping("/api/plugin/dnf_tw/logs")
@RequiredArgsConstructor
public class LogController {

    private final ExtensionClient extensionClient;

    @Data
    public static class RechargeLogVO {
        private String sourceKey;
        private Integer uid;
        private Integer action;
        private Integer number;
        private String ip;
        private String time;
    }

    @Data
    public static class OperateLogVO {
        private String sourceKey;
        private String username;
        private String action;
        private String result;
        private String ip;
        private String time;
    }

    @GetMapping("/recharge")
    public Result<Map<String, Object>> recharge(@RequestParam(required = false) String sourceKey,
                                                @RequestParam(required = false) String uid,
                                                @RequestParam(defaultValue = "1") int page,
                                                @RequestParam(defaultValue = "20") int size) {
        List<RechargeLogVO> all = extensionClient.listAll(RechargeLogResource.class).stream()
                .map(r -> toVO(r.getSpec()))
                .filter(vo -> vo.getUid() != null)
                .filter(vo -> sourceKey == null || sourceKey.isBlank()
                        || sourceKey.equals(vo.getSourceKey()))
                .filter(vo -> uid == null || uid.isBlank()
                        || String.valueOf(vo.getUid()).contains(uid))
                .sorted(Comparator.comparing(RechargeLogVO::getTime,
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .collect(Collectors.toList());
        return Result.success(paged(all, page, size));
    }

    @GetMapping("/operate")
    public Result<Map<String, Object>> operate(@RequestParam(required = false) String sourceKey,
                                               @RequestParam(required = false) String action,
                                               @RequestParam(defaultValue = "1") int page,
                                               @RequestParam(defaultValue = "20") int size) {
        List<OperateLogVO> all = extensionClient.listAll(OperateLogResource.class).stream()
                .map(r -> toVO(r.getSpec()))
                .filter(vo -> sourceKey == null || sourceKey.isBlank()
                        || sourceKey.equals(vo.getSourceKey()))
                .filter(vo -> action == null || action.isBlank()
                        || (vo.getAction() != null && vo.getAction().contains(action)))
                .sorted(Comparator.comparing(OperateLogVO::getTime,
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .collect(Collectors.toList());
        return Result.success(paged(all, page, size));
    }

    private RechargeLogVO toVO(RechargeLogSpec spec) {
        RechargeLogVO vo = new RechargeLogVO();
        if (spec != null) {
            vo.setSourceKey(spec.getSourceKey());
            vo.setUid(spec.getUid());
            vo.setAction(spec.getAction());
            vo.setNumber(spec.getNumber());
            vo.setIp(spec.getIp());
            vo.setTime(formatTime(spec.getTime()));
        }
        return vo;
    }

    private OperateLogVO toVO(OperateLogSpec spec) {
        OperateLogVO vo = new OperateLogVO();
        if (spec != null) {
            vo.setSourceKey(spec.getSourceKey());
            vo.setUsername(spec.getUsername());
            vo.setAction(spec.getAction());
            vo.setResult(spec.getResult());
            vo.setIp(spec.getIp());
            vo.setTime(formatTime(spec.getTime()));
        }
        return vo;
    }

    private String formatTime(Long epochMilli) {
        if (epochMilli == null) {
            return null;
        }
        return LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(epochMilli),
                ZoneId.systemDefault()).toString();
    }

    private <T> Map<String, Object> paged(List<T> all, int page, int size) {
        Map<String, Object> resp = new HashMap<>();
        resp.put("records", all.stream()
                .skip((long) (page - 1) * size)
                .limit(size)
                .collect(Collectors.toList()));
        resp.put("total", all.size());
        resp.put("page", page);
        resp.put("size", size);
        return resp;
    }
}
