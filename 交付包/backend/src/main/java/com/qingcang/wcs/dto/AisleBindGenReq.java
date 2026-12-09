package com.qingcang.wcs.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 按模板生成作业点绑定（人工指定左右作业面）。
 *
 * <p>模板字段与业务口径一致：<b>左侧货架编码 / 库位编码、右侧货架编码 / 库位编码</b>。
 * 一行 = 一个点位 + 它服务的那一列（或那一对地堆库位）。
 * 货架在地图上的位置不来自基础数据，完全由人工在这里指定。
 *
 * <ul>
 *   <li>多层货架：给货架编码 + 列号，该列左右两侧全部层都绑到这个点位</li>
 *   <li>地堆库位：直接给左右两侧的库位编码，一个点位绑一对</li>
 * </ul>
 */
@Data
public class AisleBindGenReq {

    /** 货架库位 / 地堆库位；模板导入不传，由每行编码自动判定 */
    private String locType;

    /** 仓库：用于定位生效地图 */
    private String warehouseCode;

    /** 模板行：一行 = 一个点位 + 左右两侧的绑定目标 */
    @NotEmpty(message = "请至少配置一行绑定")
    @Valid
    private List<Row> rows;

    @Data
    public static class Row {
        /** 列号（手动配置 / 地堆用）；货架模板导入由起点~终点区间自动推列，可不填 */
        private Integer col;

        /** 作业点（手动配置 / 地堆用）；货架模板导入由区间推点位，可不填 */
        private String pointCode;

        /** 巷道编码：仅用于筛点位，非必填 */
        private String aisleCode;

        /** 起始点位ID：该巷道第 1 列对应的点位 */
        private String startPointCode;

        /** 终点点位ID：该巷道最后一列对应的点位 */
        private String endPointCode;

        /** 左侧货架编码（货架库位必填） */
        private String leftShelfCode;

        /** 左侧库位编码（地堆库位必填） */
        private String leftLocCode;

        /** 右侧货架编码（货架库位必填） */
        private String rightShelfCode;

        /** 右侧库位编码（地堆库位必填） */
        private String rightLocCode;
    }

    /** 校验失败明细 */
    @Data
    public static class Fail {
        private String side;
        private Integer col;
        private Integer layer;
        private String locCode;
        private String pointCode;
        private String reason;
    }

    @Data
    public static class Result {
        /** 新绑定上的库位数 */
        private int created;
        /** 已是同一绑定的库位数（幂等跳过） */
        private int skipped;
        /** 由旧点位改绑过来的库位数 */
        private int updated;
        private int totalLocCount;
        private List<String> warnings = new ArrayList<>();
        private List<Fail> failures = new ArrayList<>();

        public void addWarning(String w) {
            this.warnings.add(w);
        }

        public void addFailure(Fail f) {
            this.failures.add(f);
        }
    }
}
