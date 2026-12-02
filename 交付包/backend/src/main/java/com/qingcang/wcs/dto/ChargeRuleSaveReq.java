package com.qingcang.wcs.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/** 充电策略规则新增 / 编辑 */
@Data
public class ChargeRuleSaveReq {

    @NotBlank(message = "规则名称不能为空")
    private String ruleName;

    /** 规则编码：新增时留空由后端按序号生成 */
    private String ruleCode;

    private String whCode;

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
}
