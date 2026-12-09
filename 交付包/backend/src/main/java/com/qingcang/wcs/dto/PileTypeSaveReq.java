package com.qingcang.wcs.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class PileTypeSaveReq {
    @Pattern(regexp = "^[A-Za-z0-9_-]{1,32}$", message = "型号编码只能包含字母 / 数字 / 短横线 / 下划线，最多 32 位")
    private String code;

    @NotBlank(message = "型号名称不能为空")
    @Size(max = 64, message = "型号名称不超过 64 字")
    private String name;

    @Pattern(regexp = "^(物理接触|自动对接|换电)$", message = "充电方式只能是 物理接触/自动对接/换电")
    private String chargeMode;

    /** 是否需要通讯：默认否。是=走协议对接可上报在线/离线与电压电流；否=只做物理充电 */
    private Boolean needComm;

    @Min(value = 1, message = "充电位数至少 1")
    private Integer slots;

    @Pattern(regexp = "启用|停用", message = "状态只能是 启用 / 停用")
    private String status;
}
