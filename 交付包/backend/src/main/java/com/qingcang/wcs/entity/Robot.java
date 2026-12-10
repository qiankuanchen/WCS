package com.qingcang.wcs.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("t_robot")
public class Robot {
    @TableId(value = "code", type = IdType.INPUT)
    private String code;
    private String name;
    private String modelCode;
    /** 所属仓库 → t_warehouse.code，数据范围按此收敛 */
    private String warehouseCode;
    /**
     * 库区范围：ALL = 全部库区；否则为逗号分隔的库区编码（t_zone.code）。
     * 调度候选按此收敛，空值按 ALL 处理。
     */
    private String zoneScope;
    private Integer slots;
    private String serialNo;
    /** 设备 IP（非必填，IPv4/IPv6） */
    private String ipAddress;
    /** 派单优先级，数值越小越优先 */
    private Integer dispatchPriority;
    /** 空闲 / 调度中 / 作业中 / 充电 / 离线 / 异常 */
    private String runState;
    private String jobState;
    private String currentTask;
    private Integer battery;
    private Boolean online;
    /** 中控地图坐标（画布 1100×780，y 向下） */
    private Integer mapX;
    private Integer mapY;
    /** 车头方向：度，0=东，顺时针 */
    private Integer heading;
    /** 当前点位 → t_map_point.code */
    private String currentPoint;
    /** 停放点位 → t_map_point.code */
    private String parkingPoint;
    private String remark;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
