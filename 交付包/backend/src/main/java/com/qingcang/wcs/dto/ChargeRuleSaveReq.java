package com.qingcang.wcs.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.util.List;

/** 充电策略规则新增 / 编辑 */
@Data
public class ChargeRuleSaveReq {

    @NotBlank(message = "规则名称不能为空")
    private String ruleName;

    /** 规则编码：可自定义，留空由后端按序号生成 CHG-RUL-0xx */
    private String ruleCode;

    private String whCode;

    private String modelCode;

    /** 适用机器人编号（可多选）；留空 = 适用机型下全部机器人 */
    private List<String> robotCodes;

    private Integer triggerSoc;

    private Integer targetSoc;

    private Integer minOrderSoc;

    /** 闲时充电开关 开启 / 关闭 */
    private String idleChargeEnabled;

    /** 闲时充电触发电量 %；0 = 关闭 */
    private Integer idleChargeSoc;

    /** 连续空闲时长阈值 min */
    private Integer idleMinIdleMin;

    /** 低电量强制回充电量 % */
    private Integer forceChargeSoc;

    /** 紧急交换充电：当前机器人电量低于 % */
    private Integer swapLowSoc;

    /** 紧急交换充电：被交换机器人电量高出幅度 % */
    private Integer swapGapSoc;

    /** 充电前是否放下带载物 开启 / 关闭 */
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
}
