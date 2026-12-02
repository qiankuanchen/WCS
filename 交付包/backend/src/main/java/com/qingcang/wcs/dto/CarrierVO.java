package com.qingcang.wcs.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 载具列表视图：附类型名称与库区名称，避免前端二次请求 */
@Data
public class CarrierVO {
    private String code;
    private String name;
    private String typeCode;
    private String typeName;
    private String sizeMm;
    private BigDecimal ratedLoadKg;
    private String zoneCode;
    private String zoneName;
    private String locationCode;
    private String useStatus;
    private String enabled;
    private String boxSpec;
    private String remark;
    private String operator;
    private LocalDateTime updatedAt;
}
