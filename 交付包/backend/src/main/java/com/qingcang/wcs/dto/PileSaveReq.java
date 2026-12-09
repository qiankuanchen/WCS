package com.qingcang.wcs.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class PileSaveReq {
    @Pattern(regexp = "^[A-Za-z0-9_-]{1,32}$", message = "充电桩编码只能包含字母 / 数字 / 短横线 / 下划线，最多 32 位")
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

    // 电压 / 电流 / 功率不在建档时录入：由上位机实时上报，系统只接收展示（t_pile 对应列为只读）

    @Size(max = 255, message = "备注不超过 255 字")
    private String remark;
}
