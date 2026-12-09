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

    /** 所属库区：必填，库位必须归属库区 */
    @NotBlank(message = "请选择所属库区")
    private String zoneCode;

    /** 货架库位必填：起始货架编码 */
    private String shelfCode;

    /**
     * 起始货架序号（1 开始，按货架编码升序）：货架库位批量生成时，
     * 从该序号对应的货架开始，连续生成 {@link #shelfCount} 个货架的库位。
     * 不填则从所选 shelfCode 开始。
     */
    @Min(value = 1, message = "起始货架序号至少为 1")
    private Integer startShelfNo;

    /**
     * 生成货架数量：货架库位模式下一次铺几个货架，默认 1。
     * 每个货架按其「层 × 列」铺满，编码为 LOC-{货架}-{层}-{列}。
     */
    @Min(value = 1, message = "生成货架数量至少为 1")
    @Max(value = 200, message = "生成货架数量不超过 200")
    private Integer shelfCount;

    /** 库位编码前缀（非必填）：只校验特殊字符，为空则编码只由「排号-位号」组成 */
    @Pattern(regexp = "^[A-Za-z0-9_-]{0,16}$", message = "前缀只能包含字母 / 数字 / 短横线 / 下划线，最多 16 位")
    private String prefix;

    /** 起始排号（地堆库位用，默认 1）：地堆编码 = 前缀-{排号}-{位号} */
    @Min(value = 1, message = "起始排号至少为 1")
    private Integer startRow;

    /**
     * 起始序号位数（1~4），默认 2。
     * 地堆编码 = 前缀 + {起始序号:排号位数}-{位号:每排数量位数}，
     * 三段位数分别由 起始序号位数 / 排号位数 / 每排数量位数 独立控制。
     */
    @Min(value = 1, message = "起始序号位数至少 1")
    @Max(value = 4, message = "起始序号位数最多 4")
    private Integer startRowDigits;

    /** 排数 */
    @Min(value = 1, message = "排数至少 1")
    @Max(value = 50, message = "排数不超过 50")
    private Integer rows;

    /** 每排位数（地堆库位可填，货架库位取货架列数） */
    @Min(value = 1, message = "每排位数至少 1")
    @Max(value = 200, message = "每排位数不超过 200")
    private Integer positions;

    /** 起始编号位数（1~4），默认 2：控制排号段落补零 */
    @Min(value = 1, message = "起始编号位数至少 1")
    @Max(value = 4, message = "起始编号位数最多 4")
    private Integer rowDigits;

    /** 每排数量位数（1~4），默认 2：控制位号段落补零 */
    @Min(value = 1, message = "每排数量位数至少 1")
    @Max(value = 4, message = "每排数量位数最多 4")
    private Integer colDigits;

    /** 作业面：不填按位号奇偶交替 */
    private String face;

    /** 巷道：不填按库区编码推导 */
    private String aisle;

    /**
     * 作业高度(mm)：地堆库位新增时统一设置，默认 0。
     * 生成后仍可在「编辑库位」里对单个库位单独修改。
     */
    @Min(value = 0, message = "作业高度不能为负")
    @Max(value = 99999, message = "作业高度不超过 99999 mm")
    private Integer heightMm;
}
