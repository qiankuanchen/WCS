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
    @Pattern(regexp = "^RBT-[A-Z0-9]{1,8}$", message = "机器人编码格式为 RBT-字母数字，如 RBT-01")
    private String code;

    @NotBlank(message = "机器人名称不能为空")
    @Size(max = 64, message = "机器人名称不超过 64 字")
    private String name;

    @NotBlank(message = "机器人型号不能为空")
    @Size(max = 16, message = "机器人型号不超过 16 字")
    private String modelCode;

    /** 所属仓库：机器人挂在仓库下，数据范围按此收敛 */
    private String warehouseCode;

    @NotNull(message = "载货位数不能为空")
    @Min(value = 1, message = "载货位数至少 1")
    @Max(value = 64, message = "载货位数不超过 64")
    private Integer slots;

    @NotBlank(message = "序列号不能为空")
    @Size(max = 64, message = "序列号不超过 64 字")
    private String serialNo;

    /** 所属楼层区域，如 1F A 巷 */
    @Size(max = 32, message = "所属楼层区域不超过 32 字")
    private String floorArea;

    /** 派单优先级，数值越小越优先 */
    @Min(value = 1, message = "派单优先级至少 1")
    @Max(value = 999, message = "派单优先级不超过 999")
    private Integer dispatchPriority;

    @Pattern(regexp = "空闲|调度中|作业中|充电|离线|异常", message = "运行态只能是 空闲/调度中/作业中/充电/离线/异常")
    private String runState;

    /** 停放点位 → t_map_point.code，可为空（空表示按空闲调度策略默认分配） */
    @Size(max = 16, message = "停放点位编码不超过 16 字")
    private String parkingPoint;

    @Size(max = 255, message = "备注不超过 255 字")
    private String remark;

    @Min(value = 0, message = "电量不能为负")
    @Max(value = 100, message = "电量不能超过 100")
    private Integer battery;

    private Boolean online;
}
