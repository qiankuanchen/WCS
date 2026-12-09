package com.qingcang.wcs.dto;

import lombok.Data;

/** 库存快照定时配置：是否启用、每天几点生成、保留天数 */
@Data
public class StockSnapshotConfig {
    private boolean enabled;
    /** 生成时间 HH:mm，如 02:00 */
    private String generateTime;
    /** 保留天数，0 表示不清理 */
    private int keepDays;
}
