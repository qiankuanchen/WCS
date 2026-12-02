package com.qingcang.wcs.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class RoleSaveReq {

    @Pattern(regexp = "^[A-Z][A-Z0-9-]{1,23}$", message = "角色编码为 2~24 位大写字母、数字或短横线，如 ROLE-ADMIN")
    private String code;

    @NotBlank(message = "角色名称不能为空")
    @Size(max = 32, message = "角色名称不超过 32 字")
    private String name;

    @Pattern(regexp = "全部数据|本仓|本巷道|本人", message = "数据范围只能是 全部数据 / 本仓 / 本巷道 / 本人")
    private String dataScope;

    @Min(value = 0, message = "可访问菜单数不能为负")
    private Integer menuCount;

    @Min(value = 0, message = "可操作按钮数不能为负")
    private Integer buttonCount;

    @Pattern(regexp = "启用|停用", message = "状态只能是 启用 / 停用")
    private String status;

    @Size(max = 255, message = "角色说明不超过 255 字")
    private String remark;
}
