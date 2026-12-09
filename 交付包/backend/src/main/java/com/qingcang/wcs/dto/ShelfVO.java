package com.qingcang.wcs.dto;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class ShelfVO {
    private String code;
    private String name;
    private String modelCode;
    private String modelName;
    private String warehouseCode;
    private String warehouseName;
    private String zoneCode;
    private String zoneName;
    private Integer layers;
    private Integer columns;
    /** 第一层距地高度(mm) */
    private Integer firstLayerHeightMm;
    private Integer layerHeightMm;
    /** 库位编码层号 / 列号位数 */
    private Integer locLayerDigits;
    private Integer locColDigits;
    /** 货架序号位数 */
    private Integer locShelfNoDigits;
    private String status;
    private String remark;
    private String operator;
    /** 理论库位数 = layers × columns；实际库位数由库位台账落库结果给出 */
    private long capacity;
    private long locationCount;
    private LocalDateTime updatedAt;
}
