package com.qingcang.wcs.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 机器人目标对象配置：一台机器人型号可承载哪些载具类型（箱型），按 型号 × 载具类型 唯一 */
@Data
@TableName("t_robot_target")
public class RobotTarget {
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;
    private String modelCode;
    private String carrierTypeCode;
    private String status;
    private String remark;
    private String operator;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
