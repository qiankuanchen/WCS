package com.qingcang.wcs.dto;

import lombok.Data;

import java.time.LocalDateTime;

/** 自身库位视图：某台机器人的载货位（层 × 层内行 × 层内列），不含单机载具占用状态 */
@Data
public class SelfSlotVO {
    private String slotCode;
    /** 归属机器人编码 */
    private String robotCode;
    /** 机器人名称，便于列表辨认 */
    private String robotName;
    private String modelCode;
    private String modelName;
    private Integer layer;
    private Integer gridRow;
    private Integer gridCol;
    private String lockRule;
    private String remark;
    private String operator;
    private LocalDateTime updatedAt;
}
