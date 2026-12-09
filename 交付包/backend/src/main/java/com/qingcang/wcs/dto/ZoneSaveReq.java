package com.qingcang.wcs.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 库区新增 / 编辑。
 * 编码只在新增时必填（编辑时编码不可改，请求里可不带）；
 * 用不用分组由 Controller 决定：新增调用会额外校验 code，编辑走 @Valid 只校验基础字段。
 */
@Data
public class ZoneSaveReq {

    /** 库区编码：只校验特殊字符（字母 / 数字 / 短横线 / 下划线） */
    @Pattern(regexp = "^[A-Za-z0-9_-]{1,32}$", message = "库区编码只能包含字母 / 数字 / 短横线 / 下划线，最多 32 位")
    private String code;

    @NotBlank(message = "库区名称不能为空")
    @Size(max = 64, message = "库区名称不超过 64 字")
    private String name;

    @NotBlank(message = "请选择所属仓库")
    private String warehouseCode;

    @Pattern(regexp = "启用|停用", message = "状态只能是 启用 / 停用")
    private String status;

    @Size(max = 255, message = "备注不超过 255 字")
    private String remark;
}
