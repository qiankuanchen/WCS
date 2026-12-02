package com.qingcang.wcs.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
public class PileVO {
    private String code;
    private String name;
    private String typeCode;
    private String typeName;
    private String pointCode;
    private String pointName;
    private String status;
    private BigDecimal voltage;
    private BigDecimal currentA;
    private BigDecimal powerKw;
    private String chargingRobot;
    private Integer robotBattery;
    private String remark;
    private String operator;
    private LocalDateTime updatedAt;
}
