package com.qingcang.wcs.dto;

import lombok.Data;

import java.time.LocalDateTime;

/** 自身库位视图：附机器人名称 / 型号 / 当前载具类型 */
@Data
public class SelfSlotVO {
    private String slotCode;
    private String robotCode;
    private String robotName;
    private String modelCode;
    private String modelName;
    private Integer layer;
    private Integer col;
    private String carrierCode;
    private String carrierTypeName;
    private String slotStatus;
    private String lockRule;
    private String remark;
    private String operator;
    private LocalDateTime updatedAt;
}
