package com.qingcang.wcs.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 智能充电策略规则：按机型维护触发 / 选桩 / 排队 / 接单口径 */
@Data
@TableName("t_charge_rule")
public class ChargeRule {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String whCode;

    private String ruleCode;

    private String ruleName;

    private String modelCode;

    /** 适用机器人编号，逗号分隔；空 = 适用机型下全部机器人 */
    private String robotCodes;

    private Integer triggerSoc;

    private Integer targetSoc;

    private Integer minOrderSoc;

    /** 闲时充电开关：开启 / 关闭 */
    private String idleChargeEnabled;

    /** 闲时充电触发电量 %；0 = 关闭闲时充电 */
    private Integer idleChargeSoc;

    /** 连续空闲达到该时长(min) 才走闲时充电 */
    private Integer idleMinIdleMin;

    /** 低电量强制回充电量 % */
    private Integer forceChargeSoc;

    /** 紧急交换充电：当前机器人电量低于该值 % */
    private Integer swapLowSoc;

    /** 紧急交换充电：被交换机器人电量需高出该幅度 % */
    private Integer swapGapSoc;

    /** 充电前是否放下带载物：开启 / 关闭 */
    private String unloadBeforeCharge;

    private Integer maxChargeMin;

    private Integer retryTimes;

    private Integer retryIntervalSec;

    private String allowOrderCharging;

    private String preemptRule;

    private String afterFullAction;

    private String activePeriod;

    private String status;

    private String remark;

    private String operator;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
