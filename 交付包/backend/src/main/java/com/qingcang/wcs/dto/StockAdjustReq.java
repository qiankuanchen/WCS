package com.qingcang.wcs.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 库存人工调整：盘盈（增加箱数）/ 盘亏（减少箱数）。
 * 一次只调整一个库位的库存，变更写入作业日志便于追溯。
 */
@Data
public class StockAdjustReq {

    /** 库位编码：库存行唯一键 */
    @NotBlank(message = "请选择要调整的库位")
    private String locationCode;

    /** 调整类型：盘盈 / 盘亏 */
    @NotBlank(message = "请选择调整类型")
    @Pattern(regexp = "盘盈|盘亏", message = "调整类型只能是 盘盈 / 盘亏")
    private String adjustType;

    /** 调整箱数：正数，含义由 adjustType 决定（盘盈加、盘亏减） */
    @NotNull(message = "请填写调整箱数")
    @Min(value = 1, message = "调整箱数至少 1")
    @Max(value = 9999, message = "调整箱数不超过 9999")
    private Integer boxCount;

    @Size(max = 255, message = "备注不超过 255 字")
    private String remark;
}
