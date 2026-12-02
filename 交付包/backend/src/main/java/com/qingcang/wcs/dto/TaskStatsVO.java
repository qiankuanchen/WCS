package com.qingcang.wcs.dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 中控地图「今日任务统计」面板（原型 P14）。
 * 口径：按订单任务入池时间（t_task.access_time）统计当日任务；
 * 「已取消 / 已挂起」计入异常，不计入完成。
 */
@Data
public class TaskStatsVO {

    /** 统计日期 yyyy-MM-dd */
    private String date;
    /** 当日无任务时回落到库内最近有任务的一天，前端脚注需注明 */
    private Boolean fallback;
    private Integer total;
    private List<Row> rows = new ArrayList<>();

    @Data
    public static class Row {
        /** 待分车 / 已分车待执行 / 执行中 / 执行完成 / 异常 */
        private String key;
        private Integer value;
        /** 对应任务号，悬浮提示与跳转用 */
        private List<String> taskNos = new ArrayList<>();

        public Row(String key, List<String> taskNos) {
            this.key = key;
            this.taskNos = taskNos;
            this.value = taskNos.size();
        }
    }
}
