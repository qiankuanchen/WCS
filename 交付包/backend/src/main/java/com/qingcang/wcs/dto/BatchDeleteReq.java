package com.qingcang.wcs.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 通用批量删除：各模块共用。
 * 逐条执行单条删除逻辑，失败行不回滚其它行，返回成功数与失败明细。
 */
@Data
public class BatchDeleteReq {

    @NotEmpty(message = "请选择要删除的记录")
    @Size(max = 500, message = "单次最多 500 条，超出请分片删除")
    private List<String> codes;

    /** 失败明细回显用 */
    @Data
    public static class Result {
        private int total;
        private int successCount;
        private int failCount;
        private List<Fail> failures = new ArrayList<>();

        public void addFail(String code, String reason) {
            Fail f = new Fail();
            f.setCode(code);
            f.setReason(reason);
            this.failures.add(f);
        }
    }

    @Data
    public static class Fail {
        private String code;
        private String reason;
    }
}
