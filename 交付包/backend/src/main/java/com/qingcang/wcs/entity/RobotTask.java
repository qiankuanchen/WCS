package com.qingcang.wcs.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 机器人任务（原型 P15）：同一 RTK 任务号可按子任务拆分多条 */
@Data
@TableName("t_robot_task")
public class RobotTask {
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;
    private String taskNo;
    private Integer seq;
    private String wcsNo;
    private String robotCode;
    /** 移动 / 拣货出库 / 补货入库 */
    private String taskType;
    private String fromPoint;
    private String toPoint;
    /** 待分派 / 已分派 / 执行中 / 已挂起 / 已完成 / 人工完成 / 人工取消（人工点的）/ 已取消（系统取消）/ 异常 */
    private String status;
    private LocalDateTime dispatchAt;
    private LocalDateTime finishAt;
    private String pathNodes;
    private String remark;
    private String operator;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
