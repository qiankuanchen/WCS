package com.qingcang.wcs.dto;

import lombok.Data;

import java.time.LocalDateTime;

/** 机器人任务视图：附执行机器人名称 */
@Data
public class RobotTaskVO {
    private Long id;
    private String taskNo;
    private Integer seq;
    private String wcsNo;
    private String robotCode;
    private String robotName;
    private String taskType;
    private String fromPoint;
    private String toPoint;
    private String status;
    private LocalDateTime dispatchAt;
    private LocalDateTime finishAt;
    private String pathNodes;
    private String remark;
    private String operator;
    private LocalDateTime updatedAt;
}
