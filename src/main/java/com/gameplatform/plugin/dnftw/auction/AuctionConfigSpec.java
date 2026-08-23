package com.gameplatform.plugin.dnftw.auction;

import lombok.Data;

@Data
public class AuctionConfigSpec {
    /** 关联实例（配置归属） */
    private Long instanceId;
    /** 拍卖行主表所在库 */
    private String auctionDb = "taiwan_cain_auction_gold";
    /** 宿主机停拍卖行命令；空 = 按实例容器名自动生成（见 AuctionService#config） */
    private String stopCmd = "";
    /** 宿主机启拍卖行命令；空 = 自动生成 */
    private String startCmd = "";
    /** 扫货价格浮动上下限（对系统价） */
    private double priceJitter = 0.2;
}
