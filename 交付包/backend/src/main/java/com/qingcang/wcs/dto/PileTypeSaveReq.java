package com.qingcang.wcs.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;

@Data
public class PileTypeSaveReq {
    @Pattern(regexp = "^[A-Z][A-Z0-9-]{1,15}$", message = "型号编码为 2~16 位大写字母、数字或短横线，如 CHG-MODEL-A1")
    private String code;

    @NotBlank(message = "型号名称不能为空")
    @Size(max = 64, message = "型号名称不超过 64 字")
    private String name;

    @Pattern(regexp = "^(物理接触|自动对接|换电)$", message = "充电方式只能是 物理接触/自动对接/换电")
    private String chargeMode;

    private BigDecimal ratedPowerKw;
    private BigDecimal outputVoltageV;
    private BigDecimal outputCurrentA;

    @Min(value = 1, message = "充电位数至少 1")
    private Integer slots;

    @Size(max = 64, message = "适配机型不超过 64 字")
    private String fitModels;

    @Pattern(regexp = "启用|停用", message = "状态只能是 启用 / 停用")
    private String status;
}
