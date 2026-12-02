package com.qingcang.wcs.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 载具台账：周转箱 / 料盘 / 托盘等物理容器 */
@Data
@TableName("t_carrier")
public class Carrier {
    @TableId(value = "code", type = IdType.INPUT)
    private String code;
    private String name;
    /** 载具类型 → t_carrier_type.code */
    private String typeCode;
    private String sizeMm;
    private BigDecimal ratedLoadKg;
    /** 所属区域（库区） */
    private String zoneCode;
    /** 当前库位 */
    private String locationCode;
    /** 在库 / 在车 / 在途 / 空闲 / 停用 */
    private String useStatus;
    /** 启用 / 停用（运行期开关） */
    private String enabled;
    private String boxSpec;
    private String remark;
    private String operator;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public boolean busy() {
        return "在车".equals(useStatus) || "在途".equals(useStatus);
    }
}
