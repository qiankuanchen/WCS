package com.qingcang.wcs.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 机器人自身库位（原型 P05）：机器人本体的载货位台账 */
@Data
@TableName("t_self_slot")
public class SelfSlot {
    @TableId(value = "slot_code", type = IdType.INPUT)
    private String slotCode;
    /** 所属仓库 */
    private String whCode;
    private String robotCode;
    private String modelCode;
    private Integer layer;
    private Integer col;
    private String carrierCode;
    /** 空闲 / 占用 / 锁定 */
    private String slotStatus;
    /** 取放箱时锁定 / 常锁 / 不锁 */
    private String lockRule;
    private String remark;
    private String operator;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
