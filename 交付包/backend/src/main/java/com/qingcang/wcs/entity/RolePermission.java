package com.qingcang.wcs.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/** 角色-权限（菜单 / 按钮） */
@Data
@TableName("t_role_permission")
public class RolePermission {
    private String roleCode;
    /** MENU:P06 菜单可见 / BTN:P06:CREATE 按钮可操作 */
    private String permCode;
}
