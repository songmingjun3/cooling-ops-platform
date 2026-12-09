package com.cooling.platform.service.impl;

import com.cooling.platform.common.constant.AcquisitionConstants;
import com.cooling.platform.common.exception.BusinessException;
import com.cooling.platform.dto.AcquisitionConfigDTO;
import com.cooling.platform.entity.SystemConfig;
import com.cooling.platform.mapper.SystemConfigMapper;
import com.cooling.platform.scheduler.AcquisitionScheduler;
import com.cooling.platform.security.SecurityAudit;
import com.cooling.platform.service.AcquisitionConfigService;
import com.cooling.platform.service.BusinessAccess;
import com.cooling.platform.vo.AcquisitionConfigVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * 采集周期配置业务实现（MM-05）。
 *
 * <p>配置以毫秒存放在 {@code system_config}，对外统一用秒，避免前端出现 3000 这类不直观的值。
 * 保存后同步重排调度器，使新周期对后续采集立即生效；重启时由
 * {@link AcquisitionScheduler} 读回同一条配置，保证刷新或重启后仍是最新值。</p>
 *
 * @author 宋明军
 * @since 1.0.0
 */
@Slf4j
@Service
public class AcquisitionConfigServiceImpl implements AcquisitionConfigService {

    private final SystemConfigMapper configMapper;

    private final AcquisitionScheduler scheduler;

    private final SecurityAudit audit;

    /** 采集任务是否启用，仅用于回显。 */
    @Value("${cooling.acquisition.enabled:true}")
    private boolean acquisitionEnabled;

    /**
     * 构造服务。
     *
     * @param configMapper 系统配置访问接口
     * @param scheduler    采集计划调度器
     * @param audit        安全审计
     */
    public AcquisitionConfigServiceImpl(SystemConfigMapper configMapper, AcquisitionScheduler scheduler,
                                        SecurityAudit audit) {
        this.configMapper = configMapper;
        this.scheduler = scheduler;
        this.audit = audit;
    }

    @Override
    public AcquisitionConfigVO current() {
        SystemConfig saved = configMapper.selectByKey(AcquisitionConstants.KEY_INTERVAL);
        AcquisitionConfigVO vo = new AcquisitionConfigVO();
        vo.setIntervalSeconds(toSeconds(saved == null ? null : saved.getConfigValue()));
        vo.setMinSeconds(AcquisitionConstants.MIN_INTERVAL_SECONDS);
        vo.setMaxSeconds(AcquisitionConstants.MAX_INTERVAL_SECONDS);
        vo.setEnabled(acquisitionEnabled);
        vo.setUpdateTime(saved == null ? null : saved.getUpdateTime());
        return vo;
    }

    @Override
    public AcquisitionConfigVO update(AcquisitionConfigDTO dto) {
        BusinessAccess.requireAdmin();
        if (dto == null || dto.getIntervalSeconds() == null) {
            throw new BusinessException(400, "采集周期不能为空");
        }
        int seconds = dto.getIntervalSeconds();
        if (seconds < AcquisitionConstants.MIN_INTERVAL_SECONDS || seconds > AcquisitionConstants.MAX_INTERVAL_SECONDS) {
            throw new BusinessException(400, "采集周期需在 "
                    + AcquisitionConstants.MIN_INTERVAL_SECONDS + " ~ "
                    + AcquisitionConstants.MAX_INTERVAL_SECONDS + " 秒之间");
        }
        // 单条 upsert 自带原子性，先落库再重排调度：即便重排失败，下次启动仍按新值生效
        configMapper.upsert(AcquisitionConstants.KEY_INTERVAL, String.valueOf(seconds * 1000L), "采集间隔毫秒");
        scheduler.reschedule(seconds * 1000L);
        audit.success("ACQUISITION_INTERVAL_UPDATE", "config:" + AcquisitionConstants.KEY_INTERVAL);
        log.info("采集周期已更新为 {} 秒", seconds);
        return current();
    }

    /** 毫秒文本转秒；缺失或非法时回落默认值，保证界面永远有可显示的数字。 */
    private int toSeconds(String millisText) {
        if (millisText == null) {
            return AcquisitionConstants.DEFAULT_INTERVAL_SECONDS;
        }
        try {
            long seconds = Math.round(Long.parseLong(millisText.trim()) / 1000.0);
            return (int) Math.min(AcquisitionConstants.MAX_INTERVAL_SECONDS,
                    Math.max(AcquisitionConstants.MIN_INTERVAL_SECONDS, seconds));
        } catch (NumberFormatException ex) {
            log.warn("采集周期配置非法，按默认值展示: value={}", millisText);
            return AcquisitionConstants.DEFAULT_INTERVAL_SECONDS;
        }
    }
}
