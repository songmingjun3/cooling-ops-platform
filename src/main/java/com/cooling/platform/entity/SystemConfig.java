package com.cooling.platform.entity;

import lombok.Data;

/**
 * 系统配置键值对（对应 {@code system_config} 表）。
 *
 * <p>用于保存采集开关、采集周期等运行期可改参数。</p>
 *
 * @author 宋明军
 * @since 1.0.0
 */
@Data
public class SystemConfig {

    /** 配置键。 */
    private String configKey;

    /** 配置值，统一以文本存储，由使用方按约定解析。 */
    private String configValue;

    /** 备注说明。 */
    private String remark;

    /** 最近一次更新时间。 */
    private String updateTime;
}
