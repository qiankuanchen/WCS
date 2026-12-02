package com.qingcang.wcs.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("t_permission")
public class Permission {
    /** 形如 location:bind / pile:state，前端按钮级权限直接用该串 */
    @TableId(value = "code", type = IdType.INPUT)
    private String code;
    private String name;
    private String module;
}
