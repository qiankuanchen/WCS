package com.qingcang.wcs.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class RoleSaveReq {

    @Pattern(regexp = "^[A-Za-z0-9_-]{1,32}$", message = "角色编码只能包含字母 / 数字 / 短横线 / 下划线，最多 32 位")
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
