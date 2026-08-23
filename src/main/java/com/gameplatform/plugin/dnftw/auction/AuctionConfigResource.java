package com.gameplatform.plugin.dnftw.auction;

import com.gameplatform.api.extension.AbstractExtension;
import com.gameplatform.plugin.extension.ExtensionModel;
import com.gameplatform.plugin.extension.Strategy;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 拍卖行配置（每实例一份，ADR-0010） */
@Data
@EqualsAndHashCode(callSuper = true)
@ExtensionModel(strategy = Strategy.MODEL_ISOLATED)
public class AuctionConfigResource extends AbstractExtension<AuctionConfigSpec> {
}
