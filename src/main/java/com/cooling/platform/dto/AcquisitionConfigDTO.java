package com.cooling.platform.dto;

import com.cooling.platform.common.constant.AcquisitionConstants;
import lombok.Data;

import javax.validation.constraints.Max;
import javax.validation.constraints.Min;
import javax.validation.constraints.NotNull;

/**
 * 采集周期修改请求（MM-05）。
 *
 * <p>以「秒」为单位提交，服务层换算为毫秒写入配置并重排调度。</p>
 *
 * @author 宋明军
 * @since 1.0.0
 */
@Data
public class AcquisitionConfigDTO {

    /** 采集周期（秒），必须为整数且落在允许区间内。 */
    @NotNull(message = "采集周期不能为空")
    @Min(value = AcquisitionConstants.MIN_INTERVAL_SECONDS, message = "采集周期不能小于 1 秒")
    @Max(value = AcquisitionConstants.MAX_INTERVAL_SECONDS, message = "采集周期不能大于 300 秒")
    private Integer intervalSeconds;
}
