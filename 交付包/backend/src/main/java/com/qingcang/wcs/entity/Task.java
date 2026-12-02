package com.qingcang.wcs.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 任务池：WCS 订单（原型 P01） */
@Data
@TableName("t_task")
public class Task {
    @TableId(value = "task_no", type = IdType.INPUT)
    private String taskNo;
    private String externalNo;
    private String source;
    private String taskType;
    private String locationCode;
    private Integer boxCount;
    private String priority;
    /** 截止时间 deadline：上游下发 / 导入带值才有，可空 */
    private LocalDateTime deadlineTime;
    private LocalDateTime accessTime;
    /** 已回报 / 未回报 / 回报失败 */
    private String reportStatus;
    private Integer robotTaskCount;
    /** 待执行 / 执行中 / 已完成 / 已取消 */
    private String taskStatus;
    private String remark;
    private String operator;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
