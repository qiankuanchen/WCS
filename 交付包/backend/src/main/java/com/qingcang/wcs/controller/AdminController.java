package com.qingcang.wcs.controller;

import com.qingcang.wcs.common.ApiResult;
import com.qingcang.wcs.common.BatchDeleteRunner;
import com.qingcang.wcs.common.OperatorHeader;
import com.qingcang.wcs.dto.BatchDeleteReq;
import com.qingcang.wcs.dto.RoleSaveReq;
import com.qingcang.wcs.dto.RoleVO;
import com.qingcang.wcs.dto.UserSaveReq;
import com.qingcang.wcs.dto.UserVO;
import com.qingcang.wcs.service.AdminService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** 系统维护：用户（P18）、角色（P19） */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class AdminController {

    private final AdminService adminService;

    // ---------------- 用户 ----------------

    @GetMapping("/users")
    public ApiResult<List<UserVO>> listUsers(@RequestParam(required = false) String keyword,
                                             @RequestParam(required = false) String roleCode,
                                             @RequestParam(required = false) String dept,
                                             @RequestParam(required = false) String status) {
        return ApiResult.ok(adminService.listUsers(keyword, roleCode, dept, status));
    }

    @PostMapping("/users")
    public ApiResult<UserVO> createUser(@RequestBody @Valid UserSaveReq req,
                                        @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(adminService.createUser(req, OperatorHeader.decode(operator)));
    }

    @PutMapping("/users/{account}")
    public ApiResult<UserVO> updateUser(@PathVariable String account,
                                        @RequestBody @Valid UserSaveReq req,
                                        @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(adminService.updateUser(account, req, OperatorHeader.decode(operator)));
    }

    @PatchMapping("/users/{account}/status")
    public ApiResult<UserVO> changeStatus(@PathVariable String account,
                                          @RequestBody Map<String, String> body,
                                          @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(adminService.changeUserStatus(account, body.get("status"), OperatorHeader.decode(operator)));
    }

    @PostMapping("/users/{account}/reset-password")
    public ApiResult<Map<String, String>> resetPassword(@PathVariable String account,
                                                        @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(adminService.resetPassword(account, OperatorHeader.decode(operator)));
    }

    @PostMapping("/users/{account}/password")
    public ApiResult<Void> changePassword(@PathVariable String account,
                                          @RequestBody Map<String, String> body,
                                          @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        adminService.changePassword(account, body.get("oldPassword"), body.get("newPassword"),
                OperatorHeader.decode(operator));
        return ApiResult.ok();
    }

    @DeleteMapping("/users/{account}")
    public ApiResult<Void> deleteUser(@PathVariable String account) {
        adminService.deleteUser(account);
        return ApiResult.ok();
    }

    /** 批量删除用户：内置管理员或仍有归属的逐条失败 */
    @PostMapping("/users/batch-delete")
    public ApiResult<BatchDeleteReq.Result> batchDeleteUser(@RequestBody @Valid BatchDeleteReq req) {
        return ApiResult.ok(BatchDeleteRunner.run(req.getCodes(), adminService::deleteUser));
    }

    // ---------------- 角色 ----------------

    @GetMapping("/roles")
    public ApiResult<List<RoleVO>> listRoles(@RequestParam(required = false) String keyword,
                                             @RequestParam(required = false) String status) {
        return ApiResult.ok(adminService.listRoles(keyword, status));
    }

    @PostMapping("/roles")
    public ApiResult<RoleVO> createRole(@RequestBody @Valid RoleSaveReq req,
                                        @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(adminService.createRole(req, OperatorHeader.decode(operator)));
    }

    @PutMapping("/roles/{code}")
    public ApiResult<RoleVO> updateRole(@PathVariable String code,
                                        @RequestBody @Valid RoleSaveReq req,
                                        @RequestHeader(value = "X-Operator", defaultValue = "system") String operator) {
        return ApiResult.ok(adminService.updateRole(code, req, OperatorHeader.decode(operator)));
    }

    @DeleteMapping("/roles/{code}")
    public ApiResult<Void> deleteRole(@PathVariable String code) {
        adminService.deleteRole(code);
        return ApiResult.ok();
    }

    /** 批量删除角色：内置角色或仍有用户的逐条失败 */
    @PostMapping("/roles/batch-delete")
    public ApiResult<BatchDeleteReq.Result> batchDeleteRole(@RequestBody @Valid BatchDeleteReq req) {
        return ApiResult.ok(BatchDeleteRunner.run(req.getCodes(), adminService::deleteRole));
    }
}
