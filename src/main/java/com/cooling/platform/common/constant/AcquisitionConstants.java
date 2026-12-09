package com.cooling.platform.common.constant;

/**
 * 数据采集模块常量。
 *
 * <p>采集周期在运行期可配置，取值范围集中在此处定义，
 * 供 DTO 校验、服务层兜底与前端提示共用同一套边界。</p>
 *
 * @author 宋明军
 * @since 1.0.0
 */
public final class AcquisitionConstants {

    /** 采集周期在 system_config 表中的键。 */
    public static final String KEY_INTERVAL = "acquisition.interval";

    /** 采集周期允许的最小值（秒）。 */
    public static final int MIN_INTERVAL_SECONDS = 1;

    /** 采集周期允许的最大值（秒）。 */
    public static final int MAX_INTERVAL_SECONDS = 300;

    /** 默认采集周期（秒），与 application.yml 的 cooling.acquisition.interval 保持一致。 */
    public static final int DEFAULT_INTERVAL_SECONDS = 3;

    private AcquisitionConstants() {
    }
}
