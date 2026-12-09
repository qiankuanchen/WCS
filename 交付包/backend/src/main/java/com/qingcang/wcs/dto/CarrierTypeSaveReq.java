package com.qingcang.wcs.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.Data;

import java.math.BigDecimal;

@Data
public class CarrierTypeSaveReq {
    @NotBlank(message = "类型编码不能为空")
    private String code;
    @NotBlank(message = "类型名称不能为空")
    private String name;

    /** 承载单位：整箱 / 整托，决定配了这条载具的机型能搬箱还是搬托 */
    @Pattern(regexp = "整箱|整托", message = "承载单位只能是 整箱 / 整托")
    private String cargoType;

    private String sizeMm;
    @PositiveOrZero(message = "额定载重不能为负")
    private BigDecimal ratedLoadKg;
    private String status;
    private String remark;
}
