package com.qingcang.wcs.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class ShelfModelSaveReq {
    /** 类型编码：必填，只校验特殊字符（字母 / 数字 / 短横线），长度上限 16 */
    @NotBlank(message = "类型编码不能为空")
    @Pattern(regexp = "^[A-Za-z0-9_-]{1,32}$", message = "类型编码只能包含字母 / 数字 / 短横线 / 下划线，最多 32 位")
    private String code;

    @NotBlank(message = "型号名称不能为空")
    @Size(max = 64, message = "型号名称不超过 64 字")
    private String name;

    @NotNull(message = "默认层数不能为空")
    @Min(value = 1, message = "默认层数至少 1")
    @Max(value = 50, message = "默认层数不超过 50")
    private Integer layers;

    @NotNull(message = "默认列数不能为空")
    @Min(value = 1, message = "默认列数至少 1")
    @Max(value = 200, message = "默认列数不超过 200")
    private Integer columns;

    @NotNull(message = "每层实际高度不能为空")
    @Min(value = 0, message = "每层实际高度不能为负")
    private Integer layerHeightMm;

    /** 第一层距地高度(mm)：第一层最低，往上每层按「每层实际高度」累加，不填按 0 */
    @Min(value = 0, message = "第一层距地高度不能为负")
    private Integer firstLayerHeightMm;

    /** 每层可用高度（净高），不填按 0 存，表示未独立配置 */
    @Min(value = 0, message = "每层可用高度不能为负")
    private Integer layerUsableHeightMm;

    @Min(value = 0, message = "承重不能为负")
    private Integer loadKg;

    @Pattern(regexp = "启用|停用", message = "状态只能是 启用 / 停用")
    private String status;
}
