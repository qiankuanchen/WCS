package com.qingcang.wcs.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

@Data
public class RobotTargetSaveReq {
    @NotBlank(message = "请选择机器人型号")
    private String modelCode;

    @NotBlank(message = "请选择目标对象（载具类型）")
    private String carrierTypeCode;

    @Pattern(regexp = "启用|停用", message = "状态只能是 启用 / 停用")
    private String status;

    private String remark;
}
