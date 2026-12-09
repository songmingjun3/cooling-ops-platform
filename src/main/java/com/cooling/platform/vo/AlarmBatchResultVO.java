package com.cooling.platform.vo;

import lombok.Data;

/**
 * 告警批量处理结果（AM-04）。
 *
 * <p>批量处理允许部分成功：已处理过、无权处理或已被他人抢先处理的记录计入 {@code skipped}，
 * 前端据此提示「处理 N 条、跳过 M 条」，而不是整批失败让用户重来。</p>
 *
 * @author 宋明军
 * @since 1.0.0
 */
@Data
public class AlarmBatchResultVO {

    /** 提交的告警条数（去重后）。 */
    private int requested;

    /** 实际处理成功的条数。 */
    private int handled;

    /** 被跳过的条数（已处理、无权限或状态已变更）。 */
    private int skipped;
}
