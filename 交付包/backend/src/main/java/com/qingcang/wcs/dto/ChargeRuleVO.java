package com.qingcang.wcs.dto;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/** 智能充电策略规则（列表 / 详情） */
@Data
public class ChargeRuleVO {

    private Long id;
    private String whCode;
    private String ruleCode;
    private String ruleName;
    private String modelCode;
    /** 适用机器人编号，空数组表示该机型全部机器人 */
    private List<String> robotCodes;
    /** 适用机器人展示串，如「RBT-01、RBT-04」或「全部机器人」 */
    private String robotSummary;
    private Integer triggerSoc;
    private Integer targetSoc;
    private Integer minOrderSoc;
    /** 触发 → 目标 合并展示，如「≤ 20% → 90%」 */
    private String triggerTarget;
    /** 闲时充电 开启 / 关闭 */
    private String idleChargeEnabled;
    private Integer idleChargeSoc;
    private Integer idleMinIdleMin;
    /** 闲时充电展示串 */
    private String idleSummary;
    /** 低电量强制回充电量 %，0 表示不强制 */
    private Integer forceChargeSoc;
    /** 强制回充展示串 */
    private String forceSummary;
    private Integer swapLowSoc;
    private Integer swapGapSoc;
    /** 紧急交换充电展示串 */
    private String swapSummary;
    /** 充电前是否放下带载物 开启 / 关闭 */
    private String unloadBeforeCharge;
    private Integer maxChargeMin;
    private Integer retryTimes;
    private Integer retryIntervalSec;
    /** 重试次数 / 间隔 合并展示 */
    private String retrySummary;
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
