package com.qingcang.wcs.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("t_pile")
public class Pile {
    /** 业务主键，非自增 */
    @TableId(value = "code", type = IdType.INPUT)
    private String code;
    private String name;
    private String typeCode;
    private String pointCode;
    /** 空闲 / 充电中 / 故障 / 离线 / 停用 */
    private String status;
    private BigDecimal voltage;
    private BigDecimal currentA;
    private BigDecimal powerKw;
    private String chargingRobot;
    private Integer robotBattery;
    private String remark;
    private String operator;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
