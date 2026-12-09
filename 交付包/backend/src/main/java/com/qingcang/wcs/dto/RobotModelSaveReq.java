package com.qingcang.wcs.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;

@Data
public class RobotModelSaveReq {

    @Pattern(regexp = "^[A-Za-z0-9_-]{1,32}$", message = "型号编码只能包含字母 / 数字 / 短横线 / 下划线，最多 32 位")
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

    private BigDecimal ratedLoadKg;
    private BigDecimal speedMps;

    /** 加速度 m/s²：选填，用于轨迹规划参考 */
    @DecimalMin(value = "0", inclusive = false, message = "加速度需大于 0")
    @DecimalMax(value = "99.99", message = "加速度不能超过 99.99 m/s²")
    private BigDecimal accelMps2;

    /** 减速度 m/s²：选填，取正值（制动能力），用于轨迹规划参考 */
    @DecimalMin(value = "0", inclusive = false, message = "减速度需大于 0")
    @DecimalMax(value = "99.99", message = "减速度不能超过 99.99 m/s²")
    private BigDecimal decelMps2;

    private String chargeMode;
    private String chargePosition;
    private String fitPileModel;

    @Pattern(regexp = "是|否", message = "自动接单只能是 是 / 否")
    private String autoDispatch;

    @Pattern(regexp = "启用|停用", message = "状态只能是 启用 / 停用")
    private String status;

    private String remark;
}
