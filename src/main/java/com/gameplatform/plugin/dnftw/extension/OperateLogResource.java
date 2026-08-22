package com.gameplatform.plugin.dnftw.extension;

import com.gameplatform.plugin.extension.ExtensionModel;
import com.gameplatform.plugin.extension.Strategy;
import com.gameplatform.api.extension.AbstractExtension;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 操作日志（插件自有数据，走 ExtensionClient）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@ExtensionModel(strategy = Strategy.MODEL_ISOLATED)
public class OperateLogResource extends AbstractExtension<OperateLogSpec> {
}
