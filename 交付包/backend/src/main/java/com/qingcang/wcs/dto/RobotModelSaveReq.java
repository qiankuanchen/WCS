package com.qingcang.wcs.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;

@Data
public class RobotModelSaveReq {

    @Pattern(regexp = "^[A-Z][A-Z0-9-]{1,23}$", message = "型号编码为 2~24 位大写字母、数字或短横线，如 R-MODEL-X1")
    private String code;

    @NotBlank(message = "型号名称不能为空")
    @Size(max = 64, message = "型号名称不超过 64 字")
    private String name;

    @NotBlank(message = "请选择轮系")
    private String wheelType;

    private String sizeMm;
    private Integer chassisRotateMm;
    private String topIdleMm;
    private String topWorkMm;

    @Min(value = 1, message = "本体载货位至少 1")
    private Integer cargoSlots;

    private BigDecimal ratedLoadKg;
    private BigDecimal speedMps;
    private Integer batteryAh;
    private String chargeMode;
    private String chargePosition;
    private String fitPileModel;

    @Pattern(regexp = "是|否", message = "自动接单只能是 是 / 否")
    private String autoDispatch;

    @Pattern(regexp = "启用|停用", message = "状态只能是 启用 / 停用")
    private String status;

    private String remark;
}
