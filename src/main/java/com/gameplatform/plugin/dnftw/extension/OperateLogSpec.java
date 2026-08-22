package com.gameplatform.plugin.dnftw.extension;

import lombok.Data;


@Data
public class OperateLogSpec {
    /** 操作发生的连接源（instance:N / profile:N，ADR-0003，支持按实例过滤） */
    private String sourceKey;
    private String username;
    private String action;
    private String result;
    private String ip;
    private Long time;
}
