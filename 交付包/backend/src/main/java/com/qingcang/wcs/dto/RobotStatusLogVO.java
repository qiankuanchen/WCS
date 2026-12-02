package com.qingcang.wcs.dto;

import lombok.Data;

import java.time.LocalDateTime;

/** 机器人状态上报日志返回体（P29） */
@Data
public class RobotStatusLogVO {
    private Long id;
    private LocalDateTime reportTime;
    private String level;
    private String robotCode;
    private String robotName;
    private String modelCode;
    private String reportType;
    private String statusCode;
    private String content;
    private String taskNo;
    private String source;
    private String detail;
}
