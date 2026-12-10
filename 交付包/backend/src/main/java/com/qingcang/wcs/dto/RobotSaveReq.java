package com.qingcang.wcs.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class RobotSaveReq {
    @Pattern(regexp = "^[A-Za-z0-9_-]{1,32}$", message = "机器人编码只能包含字母 / 数字 / 短横线 / 下划线，最多 32 位")
    private String code;

    @NotBlank(message = "机器人名称不能为空")
    @Size(max = 64, message = "机器人名称不超过 64 字")
    private String name;

    @NotBlank(message = "机器人型号不能为空")
    @Size(max = 16, message = "机器人型号不超过 16 字")
    private String modelCode;

    /** 所属仓库：机器人挂在仓库下，数据范围按此收敛 */
    private String warehouseCode;

    /**
     * 库区范围：ALL（默认）= 全部库区；或逗号分隔的库区编码，表示只在这几个库区作业。
     * 库区编码必须存在且属于同一仓库。
     */
    @Size(max = 255, message = "库区范围不超过 255 字")
    private String zoneScope;

    @NotNull(message = "载货位数不能为空")
    @Min(value = 1, message = "载货位数至少 1")
    @Max(value = 64, message = "载货位数不超过 64")
    private Integer slots;

    /** 序列号：选填，现场设备铭牌号，不参与通讯 */
    @Size(max = 64, message = "序列号不超过 64 字")
    private String serialNo;

    /** 设备 IP：必填，与上位机通讯的唯一入口，没有 IP 无法下发与回传 */
    @NotBlank(message = "设备 IP 不能为空（与上位机通讯必需）")
    @Pattern(regexp = "^(?:(?:25[0-5]|2[0-4]\\d|1\\d{2}|[1-9]?\\d)\\.){3}(?:25[0-5]|2[0-4]\\d|1\\d{2}|[1-9]?\\d)$|^[0-9a-fA-F:]{3,45}$",
            message = "IP 格式不正确，如 192.168.1.10")
    @Size(max = 45, message = "IP 不超过 45 字")
    private String ipAddress;

    /** 派单优先级，数值越小越优先 */
    @Min(value = 1, message = "派单优先级至少 1")
    @Max(value = 999, message = "派单优先级不超过 999")
    private Integer dispatchPriority;

    // 运行态（空闲 / 调度中 / 作业中 / 充电 / 异常）不在台账里维护：
    // 由机器人上报、任务派发与急停指令驱动，人工只做「上线 / 下线」。

    /** 停放点位 → t_map_point.code，可为空（空表示按空闲调度策略默认分配） */
    @Size(max = 16, message = "停放点位编码不超过 16 字")
    private String parkingPoint;

    /** 当前点位 → t_map_point.code，可编辑：现场实际位置与系统不一致时人工校正 */
    @Size(max = 16, message = "当前点位编码不超过 16 字")
    private String currentPoint;

    @Size(max = 255, message = "备注不超过 255 字")
    private String remark;

    @Min(value = 0, message = "电量不能为负")
    @Max(value = 100, message = "电量不能超过 100")
    private Integer battery;

    private Boolean online;
}
