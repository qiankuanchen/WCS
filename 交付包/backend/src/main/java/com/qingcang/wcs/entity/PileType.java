package com.qingcang.wcs.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("t_pile_type")
public class PileType {
    @TableId(value = "code", type = IdType.INPUT)
    private String code;
    private String name;
    /** 物理接触 / 自动对接 / 换电 */
    private String chargeMode;
    /** 是否需要通讯：true=走协议对接，能上报在线/离线与电压电流；false=无通讯，只做物理充电 */
    private Boolean needComm;
    private Integer slots;
    private String status;
    /** 最后操作人 */
    private String operator;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
