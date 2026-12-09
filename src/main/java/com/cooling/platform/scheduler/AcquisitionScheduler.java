package com.cooling.platform.scheduler;

import com.cooling.platform.common.constant.AcquisitionConstants;
import com.cooling.platform.entity.SystemConfig;
import com.cooling.platform.mapper.SystemConfigMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ScheduledFuture;

/**
 * 采集计划调度器（MM-05）。
 *
 * <p>采集周期支持运行期修改，因此不能再用 {@code @Scheduled} 的固定表达式：
 * 这里持有唯一一个 {@link ScheduledFuture}，修改配置时取消旧计划、按新周期重排，
 * 保证「保存后立即对后续采集生效」。启动时从 {@code system_config} 读取上次保存的周期，
 * 使重启后依然沿用最新配置。</p>
 *
 * @author 宋明军
 * @since 1.0.0
 */
@Slf4j
@Component
public class AcquisitionScheduler {

    private final TaskScheduler taskScheduler;

    private final DataAcquisitionTask task;

    private final SystemConfigMapper configMapper;

    /** 当前生效的采集周期（毫秒）。 */
    private volatile long intervalMillis = AcquisitionConstants.DEFAULT_INTERVAL_SECONDS * 1000L;

    private ScheduledFuture<?> future;

    /**
     * 构造调度器。
     *
     * @param taskScheduler 容器默认任务调度器
     * @param task          采集任务
     * @param configMapper  系统配置访问接口
     */
    public AcquisitionScheduler(TaskScheduler taskScheduler, DataAcquisitionTask task,
                                SystemConfigMapper configMapper) {
        this.taskScheduler = taskScheduler;
        this.task = task;
        this.configMapper = configMapper;
    }

    /** 启动时按已保存的配置排定采集计划。 */
    @PostConstruct
    void start() {
        intervalMillis = loadSavedIntervalMillis();
        schedule();
        log.info("采集计划已启动: 周期 {} 秒", intervalMillis / 1000);
    }

    /**
     * 按新周期重排采集计划，旧计划立即取消。
     *
     * @param millis 新周期（毫秒）
     */
    public synchronized void reschedule(long millis) {
        intervalMillis = millis;
        schedule();
        log.info("采集计划已重排: 周期 {} 秒", millis / 1000);
    }

    /**
     * 当前生效的采集周期。
     *
     * @return 周期（毫秒）
     */
    public long currentIntervalMillis() {
        return intervalMillis;
    }

    private void schedule() {
        if (future != null) {
            future.cancel(false);
        }
        Duration interval = Duration.ofMillis(intervalMillis);
        // 首次执行推迟一个周期，避免保存配置时立刻多采集一次
        future = taskScheduler.scheduleWithFixedDelay(task::collect, Instant.now().plus(interval), interval);
    }

    /** 读取已保存的周期；缺失或非法时回落到默认值，避免脏配置让采集停摆。 */
    private long loadSavedIntervalMillis() {
        SystemConfig saved = configMapper.selectByKey(AcquisitionConstants.KEY_INTERVAL);
        if (saved == null || saved.getConfigValue() == null) {
            return AcquisitionConstants.DEFAULT_INTERVAL_SECONDS * 1000L;
        }
        try {
            long millis = Long.parseLong(saved.getConfigValue().trim());
            long min = AcquisitionConstants.MIN_INTERVAL_SECONDS * 1000L;
            long max = AcquisitionConstants.MAX_INTERVAL_SECONDS * 1000L;
            return Math.min(max, Math.max(min, millis));
        } catch (NumberFormatException ex) {
            log.warn("采集周期配置非法，回落到默认值: value={}", saved.getConfigValue());
            return AcquisitionConstants.DEFAULT_INTERVAL_SECONDS * 1000L;
        }
    }
}
