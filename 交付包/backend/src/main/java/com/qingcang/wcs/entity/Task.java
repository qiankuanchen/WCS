package com.qingcang.wcs.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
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
    /** 目标库位（放货点）：移库 / 补货等需要落地库位时填写，拣货出库可空 */
    private String targetLocationCode;
    /** 承载单位：整箱 / 整托，决定可派机型（K200 只能整箱，K1000 可整托） */
    private String cargoType;
    /** 本任务占用的载具编号；系统自动生成的会在出库完成后回收 */
    private String carrierCode;
    /** 整箱 / 整托单件重量 kg（单位随承载单位） */
    private BigDecimal unitWeightKg;
    /** 规格：箱规 / 托盘尺寸 */
    private String spec;
    /** 件数明细：一件 = 1 箱或 1 托，随承载单位解释 */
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
