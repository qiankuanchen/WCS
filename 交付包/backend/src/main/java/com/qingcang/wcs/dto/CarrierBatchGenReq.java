package com.qingcang.wcs.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 载具批量生成：编号 = 前缀（选填）+ 起始序号按位数补零，依次累计。
 * 例：前缀 CR-、起始 1、位数 4、数量 10 → CR-0001 ~ CR-0010。
 */
@Data
public class CarrierBatchGenReq {

    /** 编号前缀：选填，字母 / 数字 / 短横线，留空则纯序号 */
    @Pattern(regexp = "^[A-Za-z0-9-]{0,12}$", message = "前缀只能包含字母 / 数字 / 短横线，最多 12 位")
    private String codePrefix;

    /** 起始序号：从 1 开始 */
    @NotNull(message = "请填写起始序号")
    @Min(value = 1, message = "起始序号至少为 1")
    @Max(value = 99999999, message = "起始序号不能超过 99999999")
    private Integer startSeq;

    /** 数字位数：序号补零到该位数，决定编号上限（位数 4 → 最大 9999） */
    @NotNull(message = "请填写数字位数")
    @Min(value = 1, message = "数字位数至少为 1")
    @Max(value = 8, message = "数字位数不超过 8")
    private Integer digits;

    /** 生成数量：从起始序号依次累计 */
    @NotNull(message = "请填写生成数量")
    @Min(value = 1, message = "生成数量至少为 1")
    @Max(value = 500, message = "单次最多生成 500 个，超出请分片生成")
    private Integer count;

    @NotBlank(message = "请选择载具类型")
    private String typeCode;

    @NotBlank(message = "请选择所属库区")
    private String zoneCode;

    /** 名称前缀：选填，留空用「类型名」；实际名称为 前缀 + 补零序号 */
    @Size(max = 32, message = "名称前缀不超过 32 字")
    private String namePrefix;

    @Size(max = 255, message = "备注不超过 255 字")
    private String remark;
}
