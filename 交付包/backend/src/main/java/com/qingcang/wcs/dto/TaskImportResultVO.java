package com.qingcang.wcs.dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/** 表格导入结果：批次号 + 通过/失败/重复统计 + 逐行错误明细 */
@Data
public class TaskImportResultVO {

    /** 预览（未落库）时为 null */
    private String batchNo;
    /** 是否为预览校验 */
    private boolean dryRun;
    private String fileName;
    private int rowCount;
    private int okCount;
    private int failCount;
    private int dupCount;
    /** 生成成功的 WCS 订单号（预览为空） */
    private List<String> created = new ArrayList<>();
    private List<RowError> errors = new ArrayList<>();

    @Data
    public static class RowError {
        private int rowNo;
        private String message;

        public RowError() {
        }

        public RowError(int rowNo, String message) {
            this.rowNo = rowNo;
            this.message = message;
        }
    }
}
