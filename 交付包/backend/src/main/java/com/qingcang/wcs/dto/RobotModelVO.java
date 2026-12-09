package com.qingcang.wcs.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 机器人型号列表视图：附在用台数、充电桩型号名称 */
@Data
public class RobotModelVO {
    private String code;
    private String name;
    private String wheelType;
    private String sizeMm;
    private Integer chassisRotateMm;
    private String topIdleMm;
    private String topWorkMm;
    private BigDecimal ratedLoadKg;
    private BigDecimal speedMps;
    /** 加速度 m/s² */
    private BigDecimal accelMps2;
    /** 减速度 m/s² */
    private BigDecimal decelMps2;
    /** 可承接承载单位（整箱 / 整托）：由目标对象配置 × 载具类型推导，只读展示 */
    private String cargoScope;
    private String chargeMode;
    private String chargePosition;
    private String fitPileModel;
    private String fitPileModelName;
    private String autoDispatch;
    private Integer robotCount;
    private Integer targetCount;
    private String status;
    private String remark;
    private String operator;
    private LocalDateTime updatedAt;
}
