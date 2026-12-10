package com.qingcang.wcs.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.List;

/** 中控地图编辑态保存：整版布局一次性提交，服务端按 code 做 upsert + 缺失删除 */
@Data
public class MapLayoutSaveReq {

    @NotNull(message = "缺少地图版本")
    private Long versionId;

    /** 画布宽（px）：不传则沿用版本原值 */
    private Integer canvasW;
    /** 画布高（px） */
    private Integer canvasH;

    private List<ZoneItem> zones;
    private List<PointItem> points;
    private List<LineItem> lines;

    @Data
    public static class ZoneItem {
        private Long id;
        @NotBlank(message = "区域编码不能为空")
        private String code;
        @NotBlank(message = "区域名称不能为空")
        private String name;
        @NotBlank(message = "区域类型不能为空")
        private String zoneType;
        private Integer x;
        private Integer y;
        private Integer w;
        private Integer h;
        private Boolean fixed;
    }

    @Data
    public static class PointItem {
        private Long id;
        @NotBlank(message = "点位编码不能为空")
        private String code;
        @NotBlank(message = "点位名称不能为空")
        private String name;
        @NotBlank(message = "点位类型不能为空")
        private String pointType;
        private Integer x;
        private Integer y;
        private String zone;
        private String state;
        private Boolean disabled;
        /** 仅充电桩：充电桩类型编码 → t_pile_type.code，空 = 未设置 */
        private String pileType;
        private String attrsJson;
    }

    @Data
    public static class LineItem {
        private Long id;
        @NotBlank(message = "线边编码不能为空")
        private String lineCode;
        @NotBlank(message = "起点不能为空")
        private String fromPoint;
        @NotBlank(message = "终点不能为空")
        private String toPoint;
        private Boolean forwardOn;
        private Boolean backwardOn;
        /** 正向允许机型，逗号分隔，空=全部 */
        private String allowModels;
        /** 正向车头朝向：自动 / 上 / 下 / 左 / 右（空=自动） */
        private String heading;
        /** 反向车头朝向，仅双向时生效 */
        private String headingBack;
        /** 反向允许机型，空=全部 */
        private String allowModelsBack;
    }
}
