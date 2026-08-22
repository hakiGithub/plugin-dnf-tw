package com.gameplatform.plugin.dnftw.extension;

import com.gameplatform.api.extension.AbstractExtension;
import com.gameplatform.plugin.extension.ExtensionModel;
import com.gameplatform.plugin.extension.Strategy;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 连接档案（插件自有数据，MODEL_ISOLATED，见 ADR-0003）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@ExtensionModel(strategy = Strategy.MODEL_ISOLATED)
public class DbProfileResource extends AbstractExtension<DbProfileSpec> {
}
