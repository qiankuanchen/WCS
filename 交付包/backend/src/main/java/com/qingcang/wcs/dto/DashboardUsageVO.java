package com.qingcang.wcs.dto;

import lombok.Data;

import java.util.List;

/**
 * 闲忙统计（P26「使用率 · 闲忙」）。
 * 口径：区间内每台机器人各运行态的<b>持续时长累计</b>，不是当前时刻快照。
 */
@Data
public class DashboardUsageVO {

    /** 统计区间（含首尾日） */
    private String dateFrom;
    private String dateTo;
    /** 区间天数 */
    private int days;

    /** 各状态总时长（秒），按 空闲/调度中/作业中/充电/离线/异常 顺序 */
    private List<StateDuration> states;

    /** 忙 = 作业中 + 调度中 + 充电 的累计秒数 */
    private long busySec;
    /** 闲 = 空闲 的累计秒数 */
    private long idleSec;
    /** 离线累计秒数（不计入使用率分母） */
    private long offlineSec;
    /** 异常累计秒数（不计入使用率分母） */
    private long faultSec;
    /** 使用率 = busySec ÷ (busySec + idleSec)，离线与异常不计入 */
    private double usageRate;

    /** 按机型汇总 */
    private List<ModelUsage> byModel;
    /** 按机器人明细 */
    private List<RobotUsage> byRobot;

    /**
     * 该仓库下的机器人编码 / 库位编码。
     * 前端用同一份编码集合过滤「任务统计 · 机器人任务 · 故障日志」，
     * 保证各面板与「使用率」同口径，避免前端各自维护一套仓库归属规则。
     */
    private List<String> robotCodes;
    private List<String> locationCodes;

    @Data
    public static class StateDuration {
        private String state;
        private long sec;
        private double hours;
        private double ratio;
    }

    @Data
    public static class ModelUsage {
        private String modelCode;
        private String modelName;
        private int robotCount;
        private long busySec;
        private long idleSec;
        private long offlineSec;
        private long faultSec;
        private double usageRate;
    }

    @Data
    public static class RobotUsage {
        private String robotCode;
        private String robotName;
        private String modelCode;
        private String modelName;
        private String floorArea;
        private long busySec;
        private long idleSec;
        private long offlineSec;
        private long faultSec;
        private double usageRate;
        /** 各状态秒数，键为状态名 */
        private java.util.Map<String, Long> stateSec;
    }
}
