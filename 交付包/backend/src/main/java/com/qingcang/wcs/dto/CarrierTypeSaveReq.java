package com.qingcang.wcs.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.Data;

import java.math.BigDecimal;

@Data
public class CarrierTypeSaveReq {
    @NotBlank(message = "类型编码不能为空")
    private String code;
    @NotBlank(message = "类型名称不能为空")
    private String name;
    private String sizeMm;
    @PositiveOrZero(message = "自重不能为负")
    private BigDecimal selfWeightKg;
    @PositiveOrZero(message = "额定载重不能为负")
    private BigDecimal ratedLoadKg;
    @PositiveOrZero(message = "适配库位数不能为负")
    private Integer fitLocationSlots;
    private String boxSpecs;
    private String status;
    private String remark;
}
