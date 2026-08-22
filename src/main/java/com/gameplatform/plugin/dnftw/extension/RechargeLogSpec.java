package com.gameplatform.plugin.dnftw.extension;

import lombok.Data;

/** action：1=D币（cera），2=D点（cera_point） */
@Data
public class RechargeLogSpec {
    /** 充值发生的连接源（instance:N / profile:N，ADR-0003，支持按实例过滤） */
    private String sourceKey;
    private Integer uid;
    private Integer action;
    private Integer number;
    private String ip;
    private Long time;
}
