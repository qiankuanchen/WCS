package com.qingcang.wcs.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class WarehouseSaveReq {
    /** 新增时必填，格式 WH-{2位}；编辑时忽略 */
    @Pattern(regexp = "^WH-[0-9]{2}$", message = "仓库编码格式为 WH-两位数字，如 WH-01")
    private String code;

    @NotBlank(message = "仓库名称不能为空")
    @Size(max = 64, message = "仓库名称不超过 64 字")
    private String name;

    /** 所属组织已停用录入，保留字段兼容历史数据，不再校验与展示 */
    @Size(max = 32, message = "所属组织不超过 32 字")
    private String org;

    @Size(max = 64, message = "城市不超过 64 字")
    private String city;

    @Size(max = 128, message = "地址不超过 128 字")
    private String address;

    /** 仓库类型：仅作数据记录，非必填，无业务关联 */
    @Pattern(regexp = "^(立体库 [+] 拣选区|多层货架库|缓存区 [+] 备件区|地堆)?$",
             message = "仓库类型只能是 立体库 + 拣选区 / 多层货架库 / 缓存区 + 备件区 / 地堆，或留空")
    private String warehouseType;

    @Pattern(regexp = "启用|停用", message = "状态只能是 启用 / 停用")
    private String status;

    @Size(max = 255, message = "备注不超过 255 字")
    private String remark;
}
