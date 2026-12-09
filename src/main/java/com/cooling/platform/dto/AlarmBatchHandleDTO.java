package com.cooling.platform.dto;

import lombok.Data;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotEmpty;
import javax.validation.constraints.NotNull;
import javax.validation.constraints.Size;
import java.util.List;

/**
 * 告警批量处理请求（AM-04）。
 *
 * @author 宋明军
 * @since 1.0.0
 */
@Data
public class AlarmBatchHandleDTO {

    /** 待处理的告警主键集合，单次上限 100 条，避免一次请求锁表过久。 */
    @NotEmpty(message = "请先勾选需要处理的告警")
    @Size(max = 100, message = "单次最多批量处理 100 条告警")
    private List<@NotNull(message = "告警主键不能为空") Long> ids;

    /** 处理措施，批量处理时统一写入每条告警的处理记录。 */
    @NotBlank(message = "处理措施不能为空")
    @Size(max = 200, message = "处理措施长度不能超过 200 个字符")
    private String measure;
}
