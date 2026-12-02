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
    private String boxCount;
    private String priority;
    private String deadlineTime;
    private String remark;
}
