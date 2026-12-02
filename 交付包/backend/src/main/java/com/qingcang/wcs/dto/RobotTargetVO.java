package com.qingcang.wcs.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 目标对象配置视图：本体载货位 / 额定载重取自型号，避免前端二次请求 */
@Data
public class RobotTargetVO {
    private Long id;
    private String modelCode;
    private String modelName;
    private String carrierTypeCode;
    private String carrierTypeName;
    private Integer cargoSlots;
    private BigDecimal ratedLoadKg;
    private String status;
    private String remark;
    private String operator;
    private LocalDateTime updatedAt;
}
