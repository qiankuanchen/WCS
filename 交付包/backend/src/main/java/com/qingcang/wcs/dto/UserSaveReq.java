package com.qingcang.wcs.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDate;

@Data
public class UserSaveReq {

    @Pattern(regexp = "^[a-zA-Z][a-zA-Z0-9_]{2,31}$", message = "用户账号为 3~32 位字母开头的字母、数字或下划线")
    private String account;

    @NotBlank(message = "姓名不能为空")
    @Size(max = 32, message = "姓名不超过 32 字")
    private String name;

    @NotBlank(message = "请选择所属角色")
    private String roleCode;

    /**
     * 所属部门：仓储行业固定枚举，空表示未分配。
     * 可选项与前端 USER_DEPTS 保持一致。
     */
    @Pattern(regexp = "^$|^(仓储运营部|收货入库部|上架存储部|拣选作业部|复核打包部|出库发运部|库存管理部|"
            + "设备运维部|信息技术部|质量安全部|计划调度部|单证客服部|综合管理部)$",
            message = "所属部门不在可选范围内")
    private String dept;

    /** 所属组织已停用，数据范围改由「可见仓库」区分 */
    private String visibleWarehouses;

    @Pattern(regexp = "^$|^[0-9*]{7,20}$", message = "手机号格式不正确")
    private String phone;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate expireAt;

    @Pattern(regexp = "启用|停用|锁定", message = "状态只能是 启用 / 停用 / 锁定")
    private String status;

    @Size(max = 255, message = "备注不超过 255 字")
    private String remark;
}
