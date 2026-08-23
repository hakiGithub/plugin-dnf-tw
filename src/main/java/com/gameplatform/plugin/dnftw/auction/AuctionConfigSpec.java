package com.gameplatform.plugin.dnftw.auction;

import lombok.Data;

@Data
public class AuctionConfigSpec {
    /** 关联实例（配置归属） */
    private Long instanceId;
    /** 拍卖行主表所在库 */
    private String auctionDb = "taiwan_cain_auction_gold";
    /** 宿主机停拍卖行命令（docker exec killall） */
    private String stopCmd = "docker exec -w /home/neople/auction dnf-huanjing-dnf-1-1 killall -9 df_auction_r";
    /** 宿主机启拍卖行命令 */
    private String startCmd = "docker exec -w /home/neople/auction dnf-huanjing-dnf-1-1 /data/run/start_auction.sh";
    /** 扫货价格浮动上下限（对系统价） */
    private double priceJitter = 0.2;
}
