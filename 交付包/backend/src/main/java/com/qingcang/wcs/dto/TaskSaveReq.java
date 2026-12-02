package com.qingcang.wcs.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

@Data
public class TaskSaveReq {

    /** 留空则按 WCS-xxxx 自动生成 */
    @Pattern(regexp = "^$|^WCS-[0-9]{4,8}$", message = "WCS 订单号格式为 WCS-0028")
    private String taskNo;

    private String externalNo;

    @NotBlank(message = "请选择任务来源")
    private String source;

    @NotBlank(message = "请选择任务类型")
    private String taskType;

    @NotBlank(message = "请选择作业库位")
    private String locationCode;

    @Min(value = 1, message = "箱数至少 1")
    @Max(value = 999, message = "箱数不超过 999")
    private Integer boxCount;

    @Pattern(regexp = "高|中|低", message = "优先级只能是 高 / 中 / 低")
    private String priority;

    /** 截止时间（deadline）：非必填，上游下发 / 导入带值才传，支持 yyyy-MM-dd HH:mm(:ss) */
    private String deadlineTime;

    private String remark;
}
