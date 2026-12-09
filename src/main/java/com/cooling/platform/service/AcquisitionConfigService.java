package com.cooling.platform.service;

import com.cooling.platform.dto.AcquisitionConfigDTO;
import com.cooling.platform.vo.AcquisitionConfigVO;

/**
 * 采集周期配置业务接口（MM-05）。
 *
 * @author 宋明军
 * @since 1.0.0
 */
public interface AcquisitionConfigService {

    /**
     * 读取当前采集周期配置。
     *
     * @return 当前周期与允许区间
     */
    AcquisitionConfigVO current();

    /**
     * 修改采集周期：校验通过后落库并立即重排后续采集计划。
     *
     * @param dto 新周期
     * @return 保存后的配置
     */
    AcquisitionConfigVO update(AcquisitionConfigDTO dto);
}
