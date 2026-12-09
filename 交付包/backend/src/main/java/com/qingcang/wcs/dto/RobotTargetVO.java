package com.qingcang.wcs.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 目标对象配置视图：额定载重取自型号，避免前端二次请求 */
@Data
public class RobotTargetVO {
    private Long id;
    private String modelCode;
    private String modelName;
    private String carrierTypeCode;
    private String carrierTypeName;
    /** 承载单位：整箱 / 整托（取自载具类型），决定该型号能搬箱还是搬托 */
    private String cargoType;
    private BigDecimal ratedLoadKg;
    private String status;
    private String remark;
    private String operator;
    private LocalDateTime updatedAt;
}
