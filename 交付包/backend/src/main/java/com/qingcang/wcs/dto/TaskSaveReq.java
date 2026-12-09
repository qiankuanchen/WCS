package com.qingcang.wcs.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;

@Data
public class TaskSaveReq {

    /** 留空则按 WCS+类型+8位日期+5位流水 自动生成（如 WCSPK2026120800001）；旧号 WCS-0001 仍兼容 */
    @Pattern(regexp = "^$|^WCS-[0-9]{4,8}$|^WCS[A-Z]{2}[0-9]{13}$",
            message = "WCS 订单号格式为 WCS+类型+8位日期+5位流水（如 WCSPK2026120800001），或留空由系统生成")
    private String taskNo;

    private String externalNo;

    @NotBlank(message = "请选择任务来源")
    private String source;

    @NotBlank(message = "请选择任务类型")
    private String taskType;

    @NotBlank(message = "请选择作业库位")
    private String locationCode;

    /** 目标库位（放货点）：必填 */
    @NotBlank(message = "请选择目标库位")
    private String targetLocationCode;

    /** 承载单位：整箱 / 整托，留空按整箱 */
    @Pattern(regexp = "^$|整箱|整托", message = "承载单位只能是 整箱 / 整托")
    private String cargoType;

    /** 载具编号：选填；策略「载具是否系统生成」关闭时填了就必须已登记 */
    @Size(max = 32, message = "载具编号不超过 32 字")
    private String carrierCode;

    /** 整箱 / 整托单件重量 kg：选填，用于派车重量校核 */
    @DecimalMin(value = "0.01", message = "单件重量需大于 0")
    @DecimalMax(value = "99999", message = "单件重量不能超过 99999 kg")
    private BigDecimal unitWeightKg;

    /** 规格：箱规 / 托盘尺寸，选填 */
    @Size(max = 64, message = "规格不超过 64 字")
    private String spec;

    @Min(value = 1, message = "件数至少 1")
    @Max(value = 999, message = "件数不超过 999")
    private Integer boxCount;

    @Pattern(regexp = "紧急|普通", message = "优先级只能是 紧急 / 普通")
    private String priority;

    /** 截止时间（deadline）：非必填，上游下发 / 导入带值才传，支持 yyyy-MM-dd HH:mm(:ss) */
    private String deadlineTime;

    private String remark;
}
