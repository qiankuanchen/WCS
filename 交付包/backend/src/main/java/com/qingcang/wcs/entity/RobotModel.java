package com.qingcang.wcs.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 机器人型号：被 t_robot.model_code 引用，删除前做引用守卫 */
@Data
@TableName("t_robot_model")
public class RobotModel {
    @TableId(value = "code", type = IdType.INPUT)
    private String code;
    private String name;
    /** 两轮差速 / 四轮差速 / 麦克纳姆轮 */
    private String wheelType;
    private String sizeMm;
    /** 底盘旋转范围（直径 mm） */
    private Integer chassisRotateMm;
    /** 上装空闲范围，如 R≤680 */
    private String topIdleMm;
    /** 上装作业范围，如 R≤1850 */
    private String topWorkMm;
    private BigDecimal ratedLoadKg;
    private BigDecimal speedMps;
    /** 加速度 m/s² */
    private BigDecimal accelMps2;
    /** 减速度 m/s²（取正值） */
    private BigDecimal decelMps2;
    /** 自动对接接触式 / 自动对接无线 / 手动插枪 / 换电 */
    private String chargeMode;
    /** 侧充 / 尾充 / 不适用 */
    private String chargePosition;
    /** 匹配充电桩型号 → t_pile_type.code */
    private String fitPileModel;
    /** 自动接单 是/否 */
    private String autoDispatch;
    private String status;
    private String remark;
    private String operator;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
