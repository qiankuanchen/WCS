package com.qingcang.wcs.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 批量建货架：按「货架前缀 + 流水」生成编码，层数列数取货架类型，
 * 建完自动按规则铺库位。
 */
@Data
public class ShelfBatchSaveReq {

    /** 货架编码前缀（非必填）：只校验特殊字符，留空则编码只有序号 */
    @Pattern(regexp = "^[A-Za-z0-9_-]{0,16}$", message = "前缀只能包含字母 / 数字 / 短横线 / 下划线，最多 16 位")
    private String prefix;

    /** 起始流水号 */
    @NotNull(message = "起始流水不能为空")
    @Min(value = 1, message = "起始流水至少 1")
    private Integer startNo;

    /** 创建数量 */
    @NotNull(message = "创建数量不能为空")
    @Min(value = 1, message = "至少创建 1 个货架")
    @Max(value = 200, message = "单次最多创建 200 个货架")
    private Integer count;

    /** 流水位数（1~3），不填按 2 */
    @Min(value = 1, message = "流水位数至少 1")
    @Max(value = 3, message = "流水位数最多 3")
    private Integer noDigits;

    /** 库位编码层号位数（1~3），不填按 2 */
    @Min(value = 1, message = "层号位数至少 1")
    @Max(value = 3, message = "层号位数最多 3")
    private Integer layerDigits;

    /** 库位编码列号位数（1~3），不填按 2 */
    @Min(value = 1, message = "列号位数至少 1")
    @Max(value = 3, message = "列号位数最多 3")
    private Integer colDigits;

    @NotBlank(message = "货架型号不能为空")
    private String modelCode;

    /** 货架只挂仓库；单仓部署不传，后端落到当前仓库 */
    private String warehouseCode;

    /** 所属库区：必填，货架必须归属库区 */
    @NotBlank(message = "请选择所属库区")
    private String zoneCode;

    /** 货架序号位数（1~3）：建货架时货架编码补零位数 */
    @Min(value = 1, message = "货架序号位数至少 1")
    @Max(value = 3, message = "货架序号位数最多 3")
    private Integer shelfNoDigits;

    /** 名称是否默认等于编码（创建后可单独改名） */
    private Boolean nameFollowCode;

    @Pattern(regexp = "启用|停用", message = "状态只能是 启用 / 停用")
    private String status;

    @Size(max = 255, message = "备注不超过 255 字")
    private String remark;
}
