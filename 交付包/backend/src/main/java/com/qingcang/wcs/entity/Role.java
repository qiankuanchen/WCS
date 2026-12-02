package com.qingcang.wcs.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 角色：被 t_user.role_code 引用，删除前做引用守卫 */
@Data
@TableName("t_role")
public class Role {
    @TableId(value = "code", type = IdType.INPUT)
    private String code;
    private String name;
    /** 全部数据 / 本仓 */
    private String dataScope;
    private Integer menuCount;
    private Integer buttonCount;
    private String status;
    private String remark;
    private String operator;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
