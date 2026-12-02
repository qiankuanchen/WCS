package com.qingcang.wcs.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** 用户视图：附角色名称 */
@Data
public class UserVO {
    private String account;
    private String name;
    private String roleCode;
    private String roleName;
    private String dept;
    private String visibleWarehouses;
    private String phone;
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate expireAt;
    private LocalDateTime lastLogin;
    private Integer loginCount;
    private String status;
    private String remark;
    private String operator;
    private LocalDateTime updatedAt;
}
