package com.qingcang.wcs.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.math.BigDecimal;

@Data
public class CarrierSaveReq {
    /** 新增时必填，形如 CR-0001；留空由服务端按序号生成 */
    private String code;
    @NotBlank(message = "载具名称不能为空")
    private String name;
    @NotBlank(message = "请选择载具类型")
    private String typeCode;
    private String sizeMm;
    private BigDecimal ratedLoadKg;
    @NotBlank(message = "请选择所属区域")
    private String zoneCode;
    private String locationCode;
    /** 在库 / 在车 / 在途 / 空闲 / 停用 */
    private String useStatus;
    /** 启用 / 停用 */
    private String enabled;
    private String boxSpec;
    private String remark;
}
