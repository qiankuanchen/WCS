package com.qingcang.wcs.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 机器人状态上报日志（P29）：下位机 / Robot OS 上报的运行状态流水，只落库不参与控制 */
@Data
@TableName("t_robot_status_log")
public class RobotStatusLog {
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;
    private LocalDateTime reportTime;
    /** ERROR / WARN / INFO / DEBUG */
    private String level;
    private String robotCode;
    /** 心跳 / 位姿 / 电量 / 任务状态 / 故障码 / 扫码 / 急停 / 充电 / 交通 */
    private String reportType;
    private String statusCode;
    private String content;
    private String taskNo;
    /** 下位机 / Robot OS / WCS */
    private String source;
    private String detail;
    private LocalDateTime createdAt;
}
