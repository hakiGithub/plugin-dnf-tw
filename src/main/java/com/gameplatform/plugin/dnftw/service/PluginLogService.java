package com.gameplatform.plugin.dnftw.service;

import com.gameplatform.plugin.dnftw.extension.OperateLogResource;
import com.gameplatform.plugin.dnftw.extension.OperateLogSpec;
import com.gameplatform.plugin.dnftw.extension.RechargeLogResource;
import com.gameplatform.plugin.dnftw.extension.RechargeLogSpec;
import com.gameplatform.plugin.extension.ExtensionClient;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.UUID;

/**
 * 插件自有日志（充值/操作）记录与查询，走 ExtensionClient（ADR-0002）。
 */
@Service
@RequiredArgsConstructor
public class PluginLogService {

    public static final int ACTION_RECHARGE_CERA = 1;
    public static final int ACTION_RECHARGE_CERA_POINT = 2;

    private final ExtensionClient extensionClient;

    public void rechargeLog(String sourceKey, int uid, int action, int number, HttpServletRequest request) {
        RechargeLogResource r = new RechargeLogResource();
        r.setName("recharge-" + UUID.randomUUID());
        RechargeLogSpec spec = new RechargeLogSpec();
        spec.setSourceKey(sourceKey);
        spec.setUid(uid);
        spec.setAction(action);
        spec.setNumber(number);
        spec.setIp(ip(request));
        spec.setTime(System.currentTimeMillis());
        r.setSpec(spec);
        extensionClient.create(r);
    }

    public void operateLog(String sourceKey, String username, String action, String result,
                           HttpServletRequest request) {
        OperateLogResource r = new OperateLogResource();
        r.setName("op-" + UUID.randomUUID());
        OperateLogSpec spec = new OperateLogSpec();
        spec.setSourceKey(sourceKey);
        spec.setUsername(username != null ? username : "system");
        spec.setAction(action);
        spec.setResult(result);
        spec.setIp(ip(request));
        spec.setTime(System.currentTimeMillis());
        r.setSpec(spec);
        extensionClient.create(r);
    }

    private String ip(HttpServletRequest request) {
        return request != null ? request.getRemoteAddr() : "";
    }
}
