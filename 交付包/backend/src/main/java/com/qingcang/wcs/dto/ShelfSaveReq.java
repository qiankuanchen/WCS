package com.qingcang.wcs.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 货架新增 / 编辑。
 * 层数、列数、每层高度、首层距地高度全部来自货架类型（t_shelf_model），
 * 前端不再手填，这里也不再接收，避免两边不一致。
 */
@Data
public class ShelfSaveReq {
    /** 新增可空（留空自动生成），编辑忽略 */
    @Pattern(regexp = "^[A-Z]{2,3}-[A-Z0-9]{1,6}$", message = "货架编码格式为 2~3 位大写字母 + 短横线 + 字母数字，如 SH-A01")
    private String code;

    /** 留空时默认取货架编码，创建后可单独改名 */
    @Size(max = 64, message = "货架名称不超过 64 字")
    private String name;

    @NotBlank(message = "货架型号不能为空")
    private String modelCode;

    /** 货架只挂仓库；库区是基础数据，不再在货架表单里选择 */
    private String warehouseCode;

    /** 所属库区：可空，需要按库区归集时再填 */
    private String zoneCode;

    /** 库位编码层号位数（1~3），不填按 2 */
    @Min(value = 1, message = "层号位数至少 1")
    @Max(value = 3, message = "层号位数最多 3")
    private Integer locLayerDigits;

    /** 库位编码列号位数（1~3），不填按 2 */
    @Min(value = 1, message = "列号位数至少 1")
    @Max(value = 3, message = "列号位数最多 3")
    private Integer locColDigits;

    @Pattern(regexp = "启用|停用", message = "状态只能是 启用 / 停用")
    private String status;

    @Size(max = 255, message = "备注不超过 255 字")
    private String remark;
}
