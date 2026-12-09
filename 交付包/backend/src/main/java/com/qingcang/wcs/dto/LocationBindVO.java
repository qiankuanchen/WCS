package com.qingcang.wcs.dto;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 作业点绑定列表行：一行 = 一个库位 + 它的作业点 + 作业面。
 * 左右两侧是不同库位，天然分成两行，不合并。
 */
@Data
public class LocationBindVO {
    private Long id;
    private String locCode;
    private String locType;
    private String warehouseCode;
    private String zoneCode;
    private String shelfCode;
    private Integer layer;
    private Integer col;
    /** 作业面：左 / 右 */
    private String workSide;
    /** 所属巷道 */
    private String aisleCode;
    private String pointCode;
    /** 点位名称（来自当前生效地图） */
    private String pointName;
    private String pointType;
    private LocalDateTime pointBindAt;
    private String pointBindBy;
    private LocalDateTime updatedAt;
}
