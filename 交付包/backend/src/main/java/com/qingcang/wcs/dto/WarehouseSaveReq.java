package com.qingcang.wcs.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class WarehouseSaveReq {
    /** 新增时必填，格式 WH-{2位}；编辑时忽略 */
    /** 仓库编码：只校验特殊字符，数字 / 大小写字母 / 短横线 / 下划线均可 */
    @Pattern(regexp = "^[A-Za-z0-9_-]{1,32}$", message = "仓库编码只能包含字母 / 数字 / 短横线 / 下划线，最多 32 位")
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

    @Pattern(regexp = "启用|停用", message = "状态只能是 启用 / 停用")
    private String status;

    @Size(max = 255, message = "备注不超过 255 字")
    private String remark;
}
