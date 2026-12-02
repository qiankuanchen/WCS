package com.qingcang.wcs.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

@Data
public class BatchBindResp {
    private int successCount;
    private List<FailItem> failed = new ArrayList<>();

    public void addFail(String locCode, String reason) {
        this.failed.add(new FailItem(locCode, reason));
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class FailItem {
        private String locCode;
        private String reason;
    }
}
