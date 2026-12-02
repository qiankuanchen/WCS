package com.qingcang.wcs.dto;

import jakarta.validation.constraints.NotEmpty;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/** 作业点绑定表格导入：按「库位编码 + 点位ID」逐行绑定，不做唯一性校验 */
@Data
public class ImportBindReq {

    @NotEmpty(message = "导入数据不能为空")
    private List<Row> rows;

    /** 缺省仓库：库位所属仓库推断失败时兜底 */
    private String warehouseCode;

    @Data
    public static class Row {
        private String locCode;
        private String pointCode;
        /** 原始行号，回显错误用 */
        private Integer rowNo;
    }

    @Data
    public static class Fail {
        private Integer rowNo;
        private String locCode;
        private String pointCode;
        private String reason;
    }

    @Data
    public static class Result {
        private int total;
        private int successCount;
        private int failCount;
        private List<Fail> failures = new ArrayList<>();

        public void addFailure(Fail f) {
            this.failures.add(f);
        }
    }
}
