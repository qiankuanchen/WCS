package com.qingcang.wcs.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class SelfSlotSaveReq {

    private String whCode;

    @NotBlank(message = "请选择所属机器人")
    private String robotCode;

    /** 机型由机器人带出，编辑时可不传 */
    private String modelCode;

    @NotNull(message = "请输入层")
    @Min(value = 1, message = "层从 1 开始")
    private Integer layer;

    @NotNull(message = "请输入列")
    @Min(value = 1, message = "列从 1 开始")
    private Integer col;

    private String carrierCode;

    @Pattern(regexp = "空闲|占用|锁定", message = "库位状态只能是 空闲 / 占用 / 锁定")
    private String slotStatus;

    @Pattern(regexp = "不锁定|取放箱时锁定|常驻锁定", message = "锁定规则只能是 不锁定 / 取放箱时锁定 / 常驻锁定")
    private String lockRule;

    @Size(max = 255, message = "备注不超过 255 字")
    private String remark;
}
