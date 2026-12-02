package com.qingcang.wcs.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 库位库存：一行 = 一个库位当前的占用情况（一个库位最多一个载具） */
@Data
@TableName("t_stock")
public class Stock {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String locationCode;
    private String warehouseCode;
    private String zoneCode;
    private String carrierCode;
    private String carrierType;
    private String materialCode;
    private Integer boxCount;
    private LocalDateTime inTime;
    /** 空闲 / 占用 / 锁定 */
    private String stockStatus;
    private String source;
    private LocalDateTime lastChange;
}
