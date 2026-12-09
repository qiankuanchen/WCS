package com.qingcang.wcs.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.math.BigDecimal;

@Data
public class CarrierSaveReq {
    /** 新增时可选，形如 CR-0001；批量生成走 batchGenerate，本字段仅用于单条编辑回显 */
    private String code;
    @NotBlank(message = "载具名称不能为空")
    private String name;
    @NotBlank(message = "请选择载具类型")
    private String typeCode;
    private String sizeMm;
    private BigDecimal ratedLoadKg;
    @NotBlank(message = "请选择所属库区")
    private String zoneCode;
    /** 启用 / 停用 */
    private String enabled;
    private String remark;
}
