package com.qingcang.wcs.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.qingcang.wcs.entity.Permission;
import com.qingcang.wcs.entity.Role;
import com.qingcang.wcs.entity.RolePermission;
import com.qingcang.wcs.mapper.PermissionMapper;
import com.qingcang.wcs.mapper.RoleMapper;
import com.qingcang.wcs.mapper.RolePermissionMapper;
import com.qingcang.wcs.rules.PermissionCatalog;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 启动时把 {@link PermissionCatalog} 同步到 t_permission，并校正角色授权。
 * <p>
 * 目录是权限点的唯一来源，表只作为可查询的镜像：每次启动整体重建，
 * 避免代码里的页面/按钮与数据库残值不一致（历史 warehouse:create 那批旧码即由此清除）。
 * 同时：清掉角色上已不存在的权限码，重算「可访问菜单 / 可操作按钮」计数。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PermissionCatalogSync implements ApplicationRunner {

    private static final String BUILTIN_ROLE = "ROLE-ADMIN";

    private final PermissionMapper permissionMapper;
    private final RoleMapper roleMapper;
    private final RolePermissionMapper rolePermMapper;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void run(ApplicationArguments args) {
        try {
            List<Permission> rows = new ArrayList<>();
            List<String> menuCodes = new ArrayList<>();
            List<String> buttonCodes = new ArrayList<>();
            for (PermissionCatalog.Page p : PermissionCatalog.PAGES) {
                rows.add(row("MENU:" + p.code(), p.name(), p.group()));
                menuCodes.add("MENU:" + p.code());
                for (PermissionCatalog.Action a : p.actions()) {
                    String code = "BTN:" + p.code() + ":" + a.name();
                    rows.add(row(code, p.name() + "-" + a.label, p.group()));
                    buttonCodes.add(code);
                }
            }
            permissionMapper.delete(null);
            for (Permission p : rows) {
                permissionMapper.insert(p);
            }

            Set<String> valid = new LinkedHashSet<>(PermissionCatalog.allCodes());
            for (Role r : roleMapper.selectList(null)) {
                if (BUILTIN_ROLE.equals(r.getCode())) {
                    patchCount(r.getCode(), menuCodes.size(), buttonCodes.size());
                    continue;
                }
                List<RolePermission> granted = rolePermMapper.selectList(
                        new LambdaQueryWrapper<RolePermission>().eq(RolePermission::getRoleCode, r.getCode()));
                List<String> keep = granted.stream().map(RolePermission::getPermCode)
                        .filter(valid::contains).distinct().toList();
                if (keep.size() != granted.size()) {
                    rolePermMapper.delete(new LambdaQueryWrapper<RolePermission>()
                            .eq(RolePermission::getRoleCode, r.getCode()));
                    for (String code : keep) {
                        RolePermission rp = new RolePermission();
                        rp.setRoleCode(r.getCode());
                        rp.setPermCode(code);
                        rolePermMapper.insert(rp);
                    }
                }
                long menus = keep.stream().filter(c -> c.startsWith("MENU:")).count();
                patchCount(r.getCode(), (int) menus, keep.size() - (int) menus);
            }
            log.info("权限点目录已同步：{} 条，角色授权已校正", rows.size());
        } catch (Exception e) {
            // 同步失败不影响启动，权限矩阵仍以代码目录为准
            log.warn("权限点目录同步失败：{}", e.getMessage());
        }
    }

    private void patchCount(String roleCode, int menus, int buttons) {
        Role patch = new Role();
        patch.setCode(roleCode);
        patch.setMenuCount(menus);
        patch.setButtonCount(buttons);
        roleMapper.updateById(patch);
    }

    private Permission row(String code, String name, String module) {
        Permission p = new Permission();
        p.setCode(code);
        p.setName(name);
        p.setModule(module);
        return p;
    }
}
