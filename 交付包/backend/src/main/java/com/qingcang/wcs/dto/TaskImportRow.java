package com.qingcang.wcs.dto;

import lombok.Data;

/** 表格导入的一行原始数据：只承载解析结果，校验与落库在 TaskService 完成 */
@Data
public class TaskImportRow {
    /** Excel 中的行号（表头为第 1 行，数据从第 2 行起） */
    private int rowNo;
    private String taskNo;
    private String externalNo;
    private String taskType;
    private String locationCode;
    /** 目标库位（放货点）：移库 / 补货等需要落地库位时填写 */
    private String targetLocationCode;
    /** 承载单位：整箱 / 整托 */
    private String cargoType;
    /** 载具编号：选填，策略要求时必须已登记 */
    private String carrierCode;
    /** 整箱 / 整托单件重量 kg */
    private String unitWeightKg;
    /** 规格：箱规 / 托盘尺寸 */
    private String spec;
    private String boxCount;
    private String priority;
    private String deadlineTime;
    private String remark;
}
