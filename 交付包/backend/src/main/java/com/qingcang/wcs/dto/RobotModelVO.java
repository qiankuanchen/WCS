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
    private Integer cargoSlots;
    private BigDecimal ratedLoadKg;
    private BigDecimal speedMps;
    private Integer batteryAh;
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
