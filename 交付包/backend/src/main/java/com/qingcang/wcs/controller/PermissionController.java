package com.qingcang.wcs.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.qingcang.wcs.common.ApiResult;
import com.qingcang.wcs.entity.Permission;
import com.qingcang.wcs.mapper.PermissionMapper;
import com.qingcang.wcs.service.PermissionService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 权限维护（P20）：按钮级权限点清单 + 角色权限矩阵（菜单 / 按钮）。
 */
@RestController
@RequestMapping("/api/v1/permissions")
@RequiredArgsConstructor
public class PermissionController {

    private final PermissionMapper permissionMapper;
    private final PermissionService permissionService;

    @GetMapping
    public ApiResult<List<Permission>> list(@RequestParam(required = false) String module) {
        LambdaQueryWrapper<Permission> w = new LambdaQueryWrapper<>();
        if (module != null && !module.isBlank()) {
            w.eq(Permission::getModule, module);
        }
        return ApiResult.ok(permissionMapper.selectList(w.orderByAsc(Permission::getModule, Permission::getCode)));
    }

    /** 当前用户权限码集合，前端用于 v-if 控制按钮 */
    @GetMapping("/mine")
    public ApiResult<List<String>> mine() {
        return ApiResult.ok(permissionMapper.selectList(null).stream()
                .map(Permission::getCode).collect(Collectors.toList()));
    }

    /** 权限矩阵：页面 + 动作 + 各角色已勾选项 */
    @GetMapping("/matrix")
    public ApiResult<Map<String, Object>> matrix() {
        return ApiResult.ok(permissionService.matrix());
    }

    /** 保存角色权限：body { permCodes: ["MENU:P06", "BTN:P06:VIEW", ...] } */
    @PutMapping("/roles/{roleCode}")
    public ApiResult<Integer> save(@PathVariable String roleCode, @RequestBody Map<String, List<String>> body) {
        return ApiResult.ok(permissionService.save(roleCode, body.get("permCodes")));
    }

    /** 某角色已授权的权限码 */
    @GetMapping("/roles/{roleCode}")
    public ApiResult<List<String>> codesOf(@PathVariable String roleCode) {
        return ApiResult.ok(permissionService.codesOf(roleCode));
    }
}
