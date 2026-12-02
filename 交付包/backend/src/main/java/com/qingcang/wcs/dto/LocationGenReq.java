package com.qingcang.wcs.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

/**
 * 手动新增库位（按规则批量展开）：
 * 编码 = 前缀-{排号:位数}-{位号:位数}，如 前缀 LOC-FLOOR、位数 2 → LOC-FLOOR-01-01。
 * 货架库位的排 / 位取货架的层 / 列，作业高度按「首层距地 + (层-1) × 每层高」推算。
 */
@Data
public class LocationGenReq {

    /** 货架库位 / 地堆库位 */
    @Pattern(regexp = "货架库位|地堆库位", message = "库位类型只能是 货架库位 / 地堆库位")
    private String locType;

    /** 所属仓库：可选，不传则落到当前仓库 */
    private String warehouseCode;

    /** 所属库区：可空（货架只挂仓库时库区为空） */
    private String zoneCode;

    /** 货架库位必填 */
    private String shelfCode;

    /** 库位编码前缀，如 LOC-FLOOR 或 LOC-A01 */
    @NotBlank(message = "库位前缀不能为空")
    @Pattern(regexp = "^[A-Z0-9][A-Z0-9-]{1,20}$", message = "前缀只能是数字 / 大写字母 / 短横线，2~21 位，如 LOC-FLOOR")
    private String prefix;

    /** 排数（地堆库位可填，货架库位取货架层数） */
    @Min(value = 1, message = "排数至少 1")
    @Max(value = 50, message = "排数不超过 50")
    private Integer rows;

    /** 每排位数（地堆库位可填，货架库位取货架列数） */
    @Min(value = 1, message = "每排位数至少 1")
    @Max(value = 200, message = "每排位数不超过 200")
    private Integer positions;

    /** 排号位数，默认 2 */
    @Min(value = 1, message = "排号位数至少 1")
    @Max(value = 4, message = "排号位数最多 4")
    private Integer rowDigits;

    /** 位号位数，默认 2 */
    @Min(value = 1, message = "位号位数至少 1")
    @Max(value = 4, message = "位号位数最多 4")
    private Integer colDigits;

    /** 作业面：不填按位号奇偶交替 */
    private String face;

    /** 巷道：不填按库区编码推导 */
    private String aisle;
}
