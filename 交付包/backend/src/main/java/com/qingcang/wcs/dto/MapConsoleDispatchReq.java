package com.qingcang.wcs.dto;

import lombok.Data;

/** 中控地图机器人抽屉「手动调度」：点位下发 / 充电下发 */
@Data
public class MapConsoleDispatchReq {

    /** move = 点位下发，charge = 充电下发 */
    private String mode;

    /** 目标点位（mode=move 必填） */
    private String pointCode;

    /** 空驶 / 取箱 / 放箱 / 交接（mode=move） */
    private String jobType;

    /** now = 立即下发，after = 当前任务完成后下发 */
    private String way;

    /** 充电策略（mode=charge） */
    private String chargeRule;

    /** 目标电量（mode=charge），默认 90 */
    private Integer targetSoc;
}
