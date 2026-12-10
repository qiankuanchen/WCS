package com.qingcang.wcs.dto;

import lombok.Data;

@Data
public class MapPointVO {
    private Long id;
    private Long mapVersionId;
    private String code;
    private String name;
    private String pointType;
    private Integer x;
    private Integer y;
    private String zone;
    private String state;
    private Boolean disabled;
    private Boolean offline;
    private Boolean fault;
    /** 仅充电桩：充电桩类型编码 → t_pile_type.code，空 = 未设置 */
    private String pileType;
    /** 由 mapVersionId 回溯，用于跨表联动展示与筛选 */
    private String warehouseCode;
    private String versionNo;
    /** 绑定到该点位的库位编码（0/1 个，多则取第一个并计数） */
    private String boundLocCode;
    private long boundLocCount;
}
