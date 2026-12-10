package com.qingcang.wcs.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 接口交互记录：WCS 与上游（WMS / RCS）之间的每次接口交互留痕。
 * 失败的可人工重试，重试次数与最后重试时间记录在本行。
 */
@Data
@TableName("t_api_log")
public class ApiLog {
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;
    private LocalDateTime apiTime;
    /** 上报（WCS→上游，如任务回报）/ 下发（上游→WCS，如任务下发指令） */
    private String direction;
    /** 接口类型：任务回报 / 任务下发 / 状态上报 */
    private String apiType;
    /** 业务单号：WCS 订单号或机器人任务号 */
    private String bizNo;
    private String endpoint;
    private String requestBody;
    private String responseBody;
    /** 成功 / 失败 */
    private String status;
    private String failReason;
    private Integer retryCount;
    private LocalDateTime lastRetryAt;
    private String operator;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
