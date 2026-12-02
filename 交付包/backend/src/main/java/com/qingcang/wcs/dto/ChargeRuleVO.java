package com.qingcang.wcs.dto;

import lombok.Data;

import java.time.LocalDateTime;

/** 智能充电策略规则（列表 / 详情） */
@Data
public class ChargeRuleVO {

    private Long id;
    private String whCode;
    private String ruleCode;
    private String ruleName;
    private String modelCode;
    private Integer triggerSoc;
    private Integer targetSoc;
    private Integer minOrderSoc;
    /** 触发 → 目标 合并展示，如「≤ 20% → 90%」 */
    private String triggerTarget;
    private String pileModelScope;
    private String pileSelect;
    /** 桩型号 + 选桩口径 合并展示 */
    private String pileSummary;
    private Integer maxChargeMin;
    private Integer retryTimes;
    private Integer retryIntervalMin;
    /** 重试次数 / 间隔 合并展示 */
    private String retrySummary;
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
