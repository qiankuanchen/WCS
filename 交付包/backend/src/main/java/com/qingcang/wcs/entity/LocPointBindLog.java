package com.qingcang.wcs.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("t_loc_point_bind_log")
public class LocPointBindLog {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String locCode;
    private String oldPointCode;
    private String newPointCode;
    /** 单个 / 批量 / 解绑 / 换版本校验 */
    private String source;
    private String operator;
    private LocalDateTime operatedAt;
    private String traceId;
}
