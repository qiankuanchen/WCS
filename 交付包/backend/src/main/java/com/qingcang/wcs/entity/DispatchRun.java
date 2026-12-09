package com.qingcang.wcs.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 调度引擎执行记录：每轮一行，可追溯"为什么这轮没派车" */
@Data
@TableName("t_dispatch_run")
public class DispatchRun {
    @TableId(type = IdType.AUTO)
    private Long id;
    private LocalDateTime startedAt;
    private LocalDateTime finishedAt;
    /** auto / manual */
    private String triggerType;
    /** running / success / skipped / failed */
    private String status;
    private Integer taskPicked;
    private Integer robotPicked;
    private Integer tripsCreated;
    private Integer tasksDispatched;
    private String skipReason;
    private String operator;
    /** 明细：每趟 robot / tripNo / tasks */
    private String detail;
    private LocalDateTime createdAt;
}
