package com.qingcang.wcs.dto;

import com.fasterxml.jackson.databind.JsonNode;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/** 中控地图总览（原型 P14）：一个地图版本的全量布局 + 实时机器人位姿 + 告警 */
@Data
public class MapConsoleVO {

    private Long versionId;
    private String warehouseCode;
    private String versionNo;
    private String fileName;
    private String floor;
    private String scanDevice;
    private LocalDateTime scannedAt;
    private Integer canvasW = 1100;
    private Integer canvasH = 780;
    /** 地图比例：1 米 = 多少画布像素；线边实际长度 = 像素距离 ÷ 该值 */
    private java.math.BigDecimal pxPerMeter;

    private Stats stats;
    private List<Zone> zones;
    private List<Point> points;
    private List<Line> lines;
    private List<Robot> robots;
    private List<Alert> alerts;

    @Data
    public static class Stats {
        private Integer points;
        private Integer disabledPoints;
        private Integer lines;
        private Integer zones;
        private Integer robots;
        private Integer onlineRobots;
        private Integer runningRobots;
        private Integer chargingRobots;
        private Integer lowBatteryRobots;
    }

    @Data
    public static class Zone {
        private Long id;
        private String code;
        private String name;
        private String zoneType;
        private Integer x;
        private Integer y;
        private Integer w;
        private Integer h;
        private Boolean fixed;
    }

    @Data
    public static class Point {
        private Long id;
        private String code;
        private String name;
        private String pointType;
        private Integer x;
        private Integer y;
        private String zone;
        /** 空闲 / 占用 / 锁定 */
        private String state;
        private Boolean disabled;
        /** 仅充电桩：人工下线（退出充电选桩） */
        private Boolean offline;
        /** 仅充电桩：人工标记故障 */
        private Boolean fault;
        /** 仅充电桩：充电桩类型编码 → t_pile_type.code，空 = 未设置 */
        private String pileType;
        /** 仅充电桩：充电桩类型名称，便于详情直接展示 */
        private String pileTypeName;
        /** 绑定库位（一个点位可被多个库位共用，这里给首个） */
        private String boundLocCode;
        private Integer boundLocCount;
        /** 当前占用该点位的任务 */
        private String taskNo;
        private JsonNode attrs;
    }

    @Data
    public static class Line {
        private Long id;
        private String lineCode;
        private String fromPoint;
        private String toPoint;
        private Integer x1;
        private Integer y1;
        private Integer x2;
        private Integer y2;
        private Boolean forwardOn;
        private Boolean backwardOn;
        /** 正向允许机型，逗号分隔，空=全部 */
        private String allowModels;
        /** 正向车头朝向：自动 / 上 / 下 / 左 / 右 */
        private String heading;
        /** 反向车头朝向（仅双向时生效） */
        private String headingBack;
        /** 反向允许机型，空=全部 */
        private String allowModelsBack;
    }

    @Data
    public static class Robot {
        private String code;
        private String name;
        private String modelCode;
        private String runState;
        private String jobState;
        private String taskNo;
        private Integer battery;
        private Boolean online;
        private Integer x;
        private Integer y;
        private Integer heading;
        private String pointCode;
        private String pointName;
        /** 停放点位 → t_map_point.code */
        private String parkingPoint;
        /** 已挂起的机器人任务（若有） */
        private String pausedTaskNo;
        /** 本体载荷（货位） */
        private Integer slots;
        /** 今日完成机器人任务数 */
        private Integer todayDone;
        /** 该机的未结束机器人任务（执行中 / 已分派 / 待分派 / 已挂起） */
        private List<TaskBrief> tasks;
    }

    /** 抽屉「任务」页用的机器人任务摘要 */
    @Data
    public static class TaskBrief {
        private String taskNo;
        private String taskType;
        private String status;
        private String fromPoint;
        private String toPoint;
        private LocalDateTime dispatchAt;
        private String remark;
    }

    @Data
    public static class Alert {
        private Long id;
        private String level;
        /** 消息分类：任务异常 / 设备故障 / 电量告警 / 路径交通 / 人工操作 / 其他 */
        private String category;
        private String title;
        private String detail;
        private LocalDateTime time;
        private String deviceCode;
        private String taskNo;
        private String source;
    }
}
