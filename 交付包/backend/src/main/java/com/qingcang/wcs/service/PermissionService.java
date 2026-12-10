package com.qingcang.wcs.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.qingcang.wcs.common.BizException;
import com.qingcang.wcs.common.ErrCode;
import com.qingcang.wcs.entity.Role;
import com.qingcang.wcs.entity.RolePermission;
import com.qingcang.wcs.entity.User;
import com.qingcang.wcs.mapper.RoleMapper;
import com.qingcang.wcs.mapper.RolePermissionMapper;
import com.qingcang.wcs.mapper.UserMapper;
import com.qingcang.wcs.rules.PermissionCatalog;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 权限维护（P20）：按角色配置「能看哪些菜单 + 能点哪些按钮」。
 * 系统管理员为内置角色，权限固定为全量，不可修改。
 */
@Service
@RequiredArgsConstructor
public class PermissionService {

    private final RoleMapper roleMapper;
    private final UserMapper userMapper;
    private final RolePermissionMapper rolePermMapper;

    private static final String BUILTIN_ROLE = "ROLE-ADMIN";

    /** 权限矩阵：页面 + 动作 + 每个角色已勾选的菜单/按钮 */
    public Map<String, Object> matrix() {
        List<Role> roles = roleMapper.selectList(new LambdaQueryWrapper<Role>()
                .orderByAsc(Role::getCode));
        Map<String, Long> userCount = userMapper.selectList(null).stream()
                .filter(u -> u.getRoleCode() != null)
                .collect(Collectors.groupingBy(User::getRoleCode, Collectors.counting()));

        List<Map<String, Object>> pages = new ArrayList<>();
        for (PermissionCatalog.Page p : PermissionCatalog.PAGES) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("code", p.code());
            m.put("name", p.name());
            m.put("group", p.group());
            m.put("actions", p.actions().stream().map(a -> Map.of("key", a.name(), "label", a.label)).toList());
            pages.add(m);
        }
        List<Map<String, Object>> actions = new ArrayList<>();
        for (PermissionCatalog.Action a : PermissionCatalog.Action.values()) {
            actions.add(Map.of("key", a.name(), "label", a.label));
        }

        List<Map<String, Object>> roleRows = new ArrayList<>();
        for (Role r : roles) {
            boolean builtin = BUILTIN_ROLE.equals(r.getCode());
            List<String> codes = builtin ? PermissionCatalog.allCodes() : codesOf(r.getCode());
            Set<String> set = new LinkedHashSet<>(codes);
            List<String> menus = pages.stream()
                    .map(p -> (String) p.get("code"))
                    .filter(c -> set.contains("MENU:" + c))
                    .toList();
            Map<String, List<String>> buttons = new LinkedHashMap<>();
            for (PermissionCatalog.Page p : PermissionCatalog.PAGES) {
                List<String> on = p.actions().stream()
                        .filter(a -> set.contains("BTN:" + p.code() + ":" + a.name()))
                        .map(Enum::name).toList();
                if (!on.isEmpty()) buttons.put(p.code(), on);
            }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("code", r.getCode());
            m.put("name", r.getName());
            m.put("dataScope", r.getDataScope());
            m.put("remark", r.getRemark());
            m.put("status", r.getStatus());
            m.put("builtin", builtin);
            m.put("userCount", userCount.getOrDefault(r.getCode(), 0L));
            m.put("menus", menus);
            m.put("buttons", buttons);
            roleRows.add(m);
        }
        roleRows.sort((a, b) -> Long.compare((Long) b.get("userCount"), (Long) a.get("userCount")));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("pages", pages);
        result.put("actions", actions);
        result.put("menuTree", PermissionCatalog.menuTree());
        result.put("roles", roleRows);
        return result;
    }

    /** 保存某角色的菜单 + 按钮授权；取消某页「查看」会联动清空该页按钮 */
    @Transactional(rollbackFor = Exception.class)
    public int save(String roleCode, List<String> permCodes) {
        Role role = roleMapper.selectById(roleCode);
        if (role == null) {
            throw BizException.of(ErrCode.PARAM_INVALID, "角色 " + roleCode + " 不存在");
        }
        if (BUILTIN_ROLE.equals(roleCode)) {
            throw BizException.of(ErrCode.PARAM_INVALID, "系统管理员为内置角色，权限不可修改");
        }
        Set<String> valid = new LinkedHashSet<>(PermissionCatalog.allCodes());
        Set<String> incoming = new LinkedHashSet<>();
        if (permCodes != null) {
            for (String c : permCodes) {
                if (valid.contains(c)) incoming.add(c);
            }
        }

        // 联动：页面没有「查看」按钮时，该页按钮全部清空
        Set<String> cleaned = new LinkedHashSet<>();
        incoming.forEach(c -> {
            if (c.startsWith("BTN:")) {
                String[] parts = c.split(":");
                String page = parts[1];
                if (!incoming.contains("BTN:" + page + ":VIEW")) return;
            }
            cleaned.add(c);
        });

        rolePermMapper.delete(new LambdaQueryWrapper<RolePermission>()
                .eq(RolePermission::getRoleCode, roleCode));
        for (String code : cleaned) {
            RolePermission rp = new RolePermission();
            rp.setRoleCode(roleCode);
            rp.setPermCode(code);
            rolePermMapper.insert(rp);
        }

        // 回写角色上的统计数，保持角色维护页口径一致
        long menuCount = cleaned.stream().filter(c -> c.startsWith("MENU:")).count();
        long btnCount = cleaned.size() - menuCount;
        Role patch = new Role();
        patch.setCode(roleCode);
        patch.setMenuCount((int) menuCount);
        patch.setButtonCount((int) btnCount);
        roleMapper.updateById(patch);
        return cleaned.size();
    }

    /** 当前登录人的权限码：管理员全量，其余按角色取授权 */
    public List<String> codesOfAccount(String account) {
        if (account == null || account.isBlank()) {
            return List.of();
        }
        User u = userMapper.selectById(account);
        if (u == null) {
            return List.of();
        }
        if (BUILTIN_ROLE.equals(u.getRoleCode())) {
            return PermissionCatalog.allCodes();
        }
        return codesOf(u.getRoleCode());
    }

    /** 角色已授权码；从未配置过的角色按「只读最小集」兜底，避免全是空白 */
    public List<String> codesOf(String roleCode) {
        List<String> codes = rolePermMapper.selectList(new LambdaQueryWrapper<RolePermission>()
                        .eq(RolePermission::getRoleCode, roleCode))
                .stream().map(RolePermission::getPermCode).toList();
        if (!codes.isEmpty()) {
            return codes;
        }
        if (BUILTIN_ROLE.equals(roleCode)) {
            return PermissionCatalog.allCodes();
        }
        // 未配置过权限的角色默认无任何菜单/按钮，必须由管理员在权限维护里显式勾选
        return List.of();
    }
}
