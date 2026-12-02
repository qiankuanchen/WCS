package com.qingcang.wcs.dto;

import lombok.Data;

import java.time.LocalDateTime;

/** 库存列表视图：附载具类型名称 */
@Data
public class StockVO {
    private Long id;
    private String locationCode;
    private String warehouseCode;
    private String zoneCode;
    private String zoneName;
    private String carrierCode;
    private String carrierType;
    private String carrierTypeName;
    private String materialCode;
    private Integer boxCount;
    private LocalDateTime inTime;
    private String stockStatus;
    private String source;
    private LocalDateTime lastChange;
}
