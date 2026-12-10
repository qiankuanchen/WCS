package com.qingcang.wcs.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class MapPointSaveReq {
    @NotNull(message = "所属地图版本不能为空")
    private Long mapVersionId;

    /**
     * 点位编码：由系统生成，调用方不必填。
     * 留空时新建会自动生成 6 位随机码，编辑则沿用原编码。
     */
    @Pattern(regexp = "^([A-Za-z0-9_-]{1,32})?$", message = "点位编码只能包含字母 / 数字 / 短横线 / 下划线，最多 32 位")
    private String code;

    @Size(max = 64, message = "点位名称不超过 64 字")
    private String name;

    @NotBlank(message = "点位类型不能为空")
    @Pattern(regexp = "^(路径点|库位点|交接点|工作站|电梯口|等待点|充电桩|禁行点)$",
             message = "点位类型只能是 路径点/库位点/交接点/工作站/电梯口/等待点（可绑定）或 充电桩/禁行点（不可绑定）")
    private String pointType;

    private Integer x;
    private Integer y;
    private String zone;

    @Pattern(regexp = "启用|停用", message = "状态只能是 启用 / 停用")
    private String state;

    private Boolean offline;
    private Boolean fault;

    /** 仅充电桩：充电桩类型编码 → t_pile_type.code；留空 = 未设置 */
    @Size(max = 32, message = "充电桩类型编码不超过 32 字")
    private String pileType;
}
