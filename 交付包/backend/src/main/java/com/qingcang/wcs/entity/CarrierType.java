package com.qingcang.wcs.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 载具类型：箱体规格底座，被 t_carrier.type_code 引用 */
@Data
@TableName("t_carrier_type")
public class CarrierType {
    @TableId(value = "code", type = IdType.INPUT)
    private String code;
    private String name;
    /** 外形尺寸 长×宽×高 */
    private String sizeMm;
    private BigDecimal selfWeightKg;
    private BigDecimal ratedLoadKg;
    /** 适配库位数 */
    private Integer fitLocationSlots;
    /** 适用箱规，斜杠分隔 */
    private String boxSpecs;
    private String status;
    private String remark;
    private String operator;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
