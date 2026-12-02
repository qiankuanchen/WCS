package com.qingcang.wcs.dto;

import lombok.Data;

import java.time.LocalDateTime;

/** 列表出参：在实体基础上带「库区数 / 库位数」，前端不展示但用于停用前置提示 */
@Data
public class WarehouseVO {
    private String code;
    private String name;
    private String org;
    private String city;
    private String address;
    private String warehouseType;
    private String remark;
    private String status;
    private String operator;
    private LocalDateTime updatedAt;
    /** 启用中的库区数量：停用仓库前必须为 0 */
    private Long activeZoneCount;
    /** 关联规模：仓库 → 库区 → 货架 → 库位，列表直接可见 */
    private Long zoneCount;
    private Long shelfCount;
    private Long locationCount;
}
