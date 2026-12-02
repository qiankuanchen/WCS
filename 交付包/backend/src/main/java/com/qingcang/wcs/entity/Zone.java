package com.qingcang.wcs.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("t_zone")
public class Zone {
    @TableId(value = "code", type = IdType.INPUT)
    private String code;
    private String name;
    private String warehouseCode;
    /** 拣选区 / 补货区 / 存储区 / 暂存区 / 充电区 / 缓存区 / 待检区 */
    private String zoneType;
    /** 启用 / 停用 */
    private String status;
    private String remark;
    private String operator;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
