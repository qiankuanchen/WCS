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

    private Integer triggerSoc;

    private Integer targetSoc;

    private Integer minOrderSoc;

    private String pileModelScope;

    private String pileSelect;

    private Integer maxChargeMin;

    private Integer retryTimes;

    private Integer retryIntervalMin;

    private String allowOrderCharging;

    private String preemptRule;

    private String afterFullAction;

    private String forceCharge;

    private String activePeriod;

    private String status;

    private String remark;

    private String operator;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
