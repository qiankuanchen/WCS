package com.qingcang.wcs.dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/** 批量建货架结果：成功的货架编码 + 生成的库位总数 + 跳过的编码及原因 */
@Data
public class ShelfBatchResultVO {
    private int shelfCount;
    private long locationCount;
    private List<String> codes = new ArrayList<>();
    private List<Skip> skipped = new ArrayList<>();

    @Data
    public static class Skip {
        private String code;
        private String reason;

        public Skip() {
        }

        public Skip(String code, String reason) {
            this.code = code;
            this.reason = reason;
        }
    }
}
