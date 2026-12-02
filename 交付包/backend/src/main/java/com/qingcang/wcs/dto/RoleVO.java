package com.qingcang.wcs.dto;

import lombok.Data;

import java.time.LocalDateTime;

/** 角色视图：附该角色下的用户数 */
@Data
public class RoleVO {
    private String code;
    private String name;
    private String dataScope;
    private Integer userCount;
    private Integer menuCount;
    private Integer buttonCount;
    private String status;
    private String remark;
    private String operator;
    private LocalDateTime updatedAt;
}
