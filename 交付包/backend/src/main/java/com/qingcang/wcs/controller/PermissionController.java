package com.qingcang.wcs.controller;

import com.qingcang.wcs.common.ApiResult;
import com.qingcang.wcs.entity.Permission;
import com.qingcang.wcs.rules.PermissionCatalog;
import com.qingcang.wcs.service.PermissionService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 权限维护（P20）：按钮级权限点清单 + 角色权限矩阵（菜单 / 按钮）。
 * <p>
 * 权限点以 {@link PermissionCatalog} 为准（与菜单、按钮一一对应），
 * 不再读取历史 t_permission 旧码；该表由 PermissionCatalogSync 在启动时同步为镜像。
 */
@RestController
@RequestMapping("/api/v1/permissions")
@RequiredArgsConstructor
public class PermissionController {

    private final PermissionService permissionService;

    @GetMapping
    public ApiResult<List<Permission>> list(@RequestParam(required = false) String module) {
        List<Permission> rows = new ArrayList<>();
        for (PermissionCatalog.Page p : PermissionCatalog.PAGES) {
            if (module != null && !module.isBlank() && !module.equals(p.group())) {
                continue;
            }
            rows.add(row("MENU:" + p.code(), p.name(), p.group()));
            for (PermissionCatalog.Action a : p.actions()) {
                rows.add(row("BTN:" + p.code() + ":" + a.name(), p.name() + "-" + a.label, p.group()));
            }
        }
        return ApiResult.ok(rows);
    }

    /** 当前登录人的权限码集合，前端用于菜单与按钮控制 */
    @GetMapping("/mine")
    public ApiResult<List<String>> mine() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        String account = auth == null ? null : auth.getName();
        return ApiResult.ok(permissionService.codesOfAccount(account));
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

    private Permission row(String code, String name, String module) {
        Permission p = new Permission();
        p.setCode(code);
        p.setName(name);
        p.setModule(module);
        return p;
    }
}
