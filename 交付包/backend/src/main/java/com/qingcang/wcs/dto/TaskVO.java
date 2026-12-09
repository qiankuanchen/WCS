package com.qingcang.wcs.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 任务池视图：附作业点位名称、已生成机器人任务数 */
@Data
public class TaskVO {
    private String taskNo;
    private String externalNo;
    private String source;
    private String taskType;
    private String locationCode;
    /** 目标库位（放货点） */
    private String targetLocationCode;
    private String locationName;
    /** 作业库位所属仓库（由 t_location.warehouse_code 带出，体现 仓库 → 库区 → 库位 链路） */
    private String warehouseCode;
    /** 承载单位：整箱 / 整托 */
    private String cargoType;
    /** 本任务占用的载具编号（系统自动生成的会在出库完成后回收） */
    private String carrierCode;
    /** 整箱 / 整托单件重量 kg */
    private BigDecimal unitWeightKg;
    /** 规格：箱规 / 托盘尺寸 */
    private String spec;
    /** 件数明细（一件 = 1 箱或 1 托） */
    private Integer boxCount;
    private String priority;
    /** 截止时间：上游下发 / 导入带值才有，无值返回 null，前端不显示 */
    private LocalDateTime deadlineTime;
    private LocalDateTime accessTime;
    private String reportStatus;
    private Integer robotTaskCount;
    private String taskStatus;
    private String remark;
    private String operator;
    private LocalDateTime updatedAt;
}
