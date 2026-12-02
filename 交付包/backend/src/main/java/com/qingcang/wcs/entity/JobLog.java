package com.qingcang.wcs.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 作业日志 / 机器人状态上报日志（原型 P03 / P29） */
@Data
@TableName("t_job_log")
public class JobLog {
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;
    private LocalDateTime logTime;
    /** 机器人编码，如 RBT-06 → t_robot.code，人工操作为空 */
    private String deviceCode;
    /** WCS 订单号，如 WCS-0043 → t_task.task_no */
    private String taskNo;
    /** 机器人任务号，如 RTK-0099 → t_robot_task.task_no */
    private String robotTaskNo;
    /** 任务 / 操作 / 设备 / 异常 */
    private String logType;
    /** INFO / WARN / ERROR */
    private String level;
    private String content;
    private String source;
    private String detail;
    private String operator;
}
