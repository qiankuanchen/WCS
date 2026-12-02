package com.qingcang.wcs.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** 系统用户：role_code → t_role.code */
@Data
@TableName("t_user")
public class User {
    @TableId(value = "account", type = IdType.INPUT)
    private String account;
    private String name;
    private String roleCode;
    private String dept;
    /** 可见仓库，斜杠分隔；全部仓库 表示不限。数据范围只按可见仓库区分，不再使用所属组织 */
    private String visibleWarehouses;
    private String phone;
    private LocalDate expireAt;
    /** 口令摘要（SHA-256），仅演示环境使用，不对外返回 */
    private String pwdHash;
    private LocalDateTime pwdUpdatedAt;
    private LocalDateTime lastLogin;
    private Integer loginCount;
    /** 启用 / 停用 / 锁定 */
    private String status;
    private String remark;
    private String operator;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
