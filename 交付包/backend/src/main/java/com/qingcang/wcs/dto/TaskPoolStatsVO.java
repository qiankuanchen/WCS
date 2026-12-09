package com.qingcang.wcs.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 任务池顶部统计（P01）。
 * 口径：只统计「今日入池」（t_task.access_time 落在当天）的订单，按 task_status 分组；
 * 不受页面筛选条件影响。当日无任务时全部为 0，不回落到其它日期。
 */
@Data
public class TaskPoolStatsVO {

    /** 统计日期 yyyy-MM-dd */
    private String date;
    /** 今日入池订单总数 */
    private Integer total;
    private List<Row> rows = new ArrayList<>();

    @Data
    @AllArgsConstructor
    public static class Row {
        /** 待执行 / 执行中 / 已完成 / 已取消 */
        private String status;
        private Integer count;
    }
}
