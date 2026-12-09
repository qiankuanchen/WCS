package com.qingcang.wcs.controller;

import com.qingcang.wcs.common.ApiResult;
import com.qingcang.wcs.dto.LoginResult;
import com.qingcang.wcs.dto.UserVO;
import com.qingcang.wcs.security.JwtUtil;
import com.qingcang.wcs.service.AdminService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 登录：账号 + 口令换取 JWT 访问令牌。
 * 校验账号状态 / 有效期 / 口令摘要后签发令牌，后续请求用 Authorization: Bearer 携带。
 */
@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AdminService adminService;
    private final JwtUtil jwtUtil;

    @PostMapping("/login")
    public ApiResult<LoginResult> login(@RequestBody Map<String, String> body) {
        UserVO u = adminService.login(body.get("account"), body.get("password"));
        LoginResult r = new LoginResult();
        r.setToken(jwtUtil.issue(u.getAccount(), u.getName(), u.getRoleCode()));
        r.setExpiresIn(jwtUtil.expireSeconds());
        r.setUser(u);
        return ApiResult.ok(r);
    }
}
