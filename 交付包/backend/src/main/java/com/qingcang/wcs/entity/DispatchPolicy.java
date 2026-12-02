package com.qingcang.wcs.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 调度策略参数：参数键 → 参数值，未落库的参数取系统基线值 */
@Data
@TableName("t_dispatch_policy")
public class DispatchPolicy {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String whCode;

    private String itemKey;

    private String itemValue;

    private String updatedBy;

    private LocalDateTime updatedAt;
}
