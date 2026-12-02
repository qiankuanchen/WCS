package com.qingcang.wcs.dto;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class ZoneVO {
    private String code;
    private String name;
    private String warehouseCode;
    /** 关联 t_warehouse.name，前端列表直接展示，免二次请求 */
    private String warehouseName;
    private String zoneType;
    private String status;
    private String remark;
    private String operator;
    /** 关联 t_shelf 计数（删除守卫依据） */
    private long shelfCount;
    /** 关联 t_location 计数（删除守卫依据） */
    private long locationCount;
    private LocalDateTime updatedAt;
}
