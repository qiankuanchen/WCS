package com.qingcang.wcs.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 机器人子任务：一条机器人任务（UID 主任务号）拆成多条分步执行明细。
 * 界面不展示，用于轨迹追溯、分步对账与异常定位。
 */
@Data
@TableName("t_robot_subtask")
public class RobotSubtask {
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;
    /** 子任务号 RST-00009-02：主任务 id 补零 5 位 + 序号 2 位 */
    private String subtaskNo;
    /** 主任务主键；重派只换 task_no，主键不变，子任务不会失联 */
    @JsonIgnore
    private Long robotTaskId;
    /** → t_task.task_no */
    private String wcsNo;
    private String robotCode;
    /** 主任务内的执行顺序，从 1 开始 */
    private Integer seq;
    /** 移动 / 取货 / 放货 / 盘点 / 充电 / 等待 */
    private String subtaskType;
    private String fromPoint;
    private String toPoint;
    /** 动作参数：库位、货架、箱数、目标电量等 */
    private String payload;
    /** 待执行 / 执行中 / 已完成 / 已跳过 / 已取消 / 异常 */
    private String status;
    private LocalDateTime startAt;
    private LocalDateTime endAt;
    private Integer costMs;
    private String pathNodes;
    private String failReason;
    private String remark;
    private String operator;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
