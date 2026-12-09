package com.qingcang.wcs.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

@Data
public class RobotTargetSaveReq {
    @NotBlank(message = "请选择机器人型号")
    private String modelCode;

    /**
     * 目标对象：载具类型编码，或特殊值 ALL（表示该型号可搬全部载具类型）。
     * ALL 是虚拟枚举，不落到 t_carrier_type，仅存于配置表。
     */
    @NotBlank(message = "请选择目标对象（载具类型）")
    private String carrierTypeCode;

    @Pattern(regexp = "启用|停用", message = "状态只能是 启用 / 停用")
    private String status;

    private String remark;
}
