package com.qingcang.wcs.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;

@Data
public class PileSaveReq {
    @Pattern(regexp = "^PILE-[A-Z0-9]{1,8}$", message = "充电桩编码格式为 PILE-字母数字，如 PILE-A01")
    private String code;

    @NotBlank(message = "充电桩名称不能为空")
    @Size(max = 64, message = "充电桩名称不超过 64 字")
    private String name;

    @NotBlank(message = "充电桩型号不能为空")
    private String typeCode;

    /** 停靠点位：可选，绑定后与地图点位联动 */
    private String pointCode;

    @Pattern(regexp = "空闲|充电中|故障|离线|停用", message = "状态只能是 空闲/充电中/故障/离线/停用")
    private String status;

    private BigDecimal voltage;
    private BigDecimal currentA;
    private BigDecimal powerKw;

    @Size(max = 255, message = "备注不超过 255 字")
    private String remark;
}
