package com.qingcang.wcs.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("t_pile_type")
public class PileType {
    @TableId(value = "code", type = IdType.INPUT)
    private String code;
    private String name;
    /** 物理接触 / 自动对接 / 换电 */
    private String chargeMode;
    private BigDecimal ratedPowerKw;
    private BigDecimal outputVoltageV;
    private BigDecimal outputCurrentA;
    private Integer slots;
    /** 适配机型，斜杠分隔，空=全部 */
    private String fitModels;
    private String status;
    /** 最后操作人 */
    private String operator;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
