package com.cooling.platform.vo;

import lombok.Data;

/**
 * 采集周期配置视图（MM-05）。
 *
 * <p>同时返回当前值与允许区间，前端无需硬编码范围即可完成校验与提示。</p>
 *
 * @author 宋明军
 * @since 1.0.0
 */
@Data
public class AcquisitionConfigVO {

    /** 当前采集周期（秒）。 */
    private int intervalSeconds;

    /** 允许的最小值（秒）。 */
    private int minSeconds;

    /** 允许的最大值（秒）。 */
    private int maxSeconds;

    /** 采集任务是否启用。 */
    private boolean enabled;

    /** 配置最近一次更新时间。 */
    private String updateTime;
}
