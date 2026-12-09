package com.qingcang.wcs.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 机器人自身库位（原型 P05）：按「机器人」定义的载货位。
 * <p>
 * 型号只决定布局模板（层 × 每层行 × 每层列），实际载货位按台生成——
 * 同型号多台机器人各有独立机构，格位必须按台区分，否则无法定位到具体某台车的某一格。
 * 编码规则：机器人编码-层-行-列，如 RBT-01-2-1-3。
 */
@Data
@TableName("t_self_slot")
public class SelfSlot {
    @TableId(value = "slot_code", type = IdType.INPUT)
    private String slotCode;
    /** 所属仓库 */
    private String whCode;
    /** 归属机器人 → t_robot.code（载货位的实际主体） */
    private String robotCode;
    /** 所属型号（冗余，便于按型号筛选与统计） */
    private String modelCode;
    /** 层号 */
    private Integer layer;
    /** 层内行号 */
    private Integer gridRow;
    /** 层内列号 */
    private Integer gridCol;
    /** 取放箱时锁定 / 常驻锁定 / 不锁定 */
    private String lockRule;
    private String remark;
    private String operator;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
