package com.qingcang.wcs.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.qingcang.wcs.common.ApiResult;
import com.qingcang.wcs.common.ErrCode;
import com.qingcang.wcs.entity.User;
import com.qingcang.wcs.mapper.UserMapper;
import com.qingcang.wcs.service.PermissionService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.List;

/**
 * 按钮级接口鉴权：按 {@link PermRules} 把写操作映射到权限码，校验当前登录人的角色是否被授权。
 * <p>
 * 系统管理员（ROLE-ADMIN）内置全量权限，直接放行；未登记的接口保持原行为（仅需登录）。
 */
@Component
@RequiredArgsConstructor
public class PermInterceptor implements HandlerInterceptor {

    private static final String BUILTIN_ROLE = "ROLE-ADMIN";

    private final UserMapper userMapper;
    private final PermissionService permissionService;
    private final ObjectMapper objectMapper;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws Exception {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        String path = request.getRequestURI();
        if (path == null || !path.startsWith("/api/")) {
            return true;
        }
        String code = PermRules.resolve(request.getMethod(), path);
        if (code == null) {
            return true;
        }
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth.getName() == null) {
            // 未登录交给 SecurityConfig 统一返回 401
            return true;
        }
        User user = userMapper.selectById(auth.getName());
        if (user == null) {
            return deny(response, "登录账号不存在，请重新登录");
        }
        String role = user.getRoleCode();
        if (BUILTIN_ROLE.equals(role)) {
            return true;
        }
        List<String> codes = permissionService.codesOf(role);
        if (codes.contains(code)) {
            return true;
        }
        return deny(response, "没有权限执行该操作，请联系管理员分配权限");
    }

    private boolean deny(HttpServletResponse response, String msg) throws Exception {
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write(objectMapper.writeValueAsString(
                ApiResult.fail(ErrCode.NO_PERMISSION, msg)));
        return false;
    }
}
