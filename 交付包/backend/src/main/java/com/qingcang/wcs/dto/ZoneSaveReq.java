package com.qingcang.wcs.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class ZoneSaveReq {
    /** 新增可空（留空由服务端按仓库生成 ZONE-xxx），编辑忽略 */
    @Pattern(regexp = "^ZONE-[A-Z0-9-]{2,11}$", message = "库区编码格式为 ZONE-大写字母数字，如 ZONE-A01")
    private String code;

    @NotBlank(message = "库区名称不能为空")
    @Size(max = 64, message = "库区名称不超过 64 字")
    private String name;

    private String warehouseCode;

    @NotBlank(message = "库区类型不能为空")
    @Pattern(regexp = "^(拣选区|补货区|存储区|暂存区|充电区|缓存区|待检区)$",
             message = "库区类型只能是 拣选区/补货区/存储区/暂存区/充电区/缓存区/待检区")
    private String zoneType;

    @Pattern(regexp = "启用|停用", message = "状态只能是 启用 / 停用")
    private String status;

    @Size(max = 255, message = "备注不超过 255 字")
    private String remark;
}
