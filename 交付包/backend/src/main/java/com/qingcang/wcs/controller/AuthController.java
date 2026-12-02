package com.qingcang.wcs.controller;

import com.qingcang.wcs.common.ApiResult;
import com.qingcang.wcs.dto.UserVO;
import com.qingcang.wcs.service.AdminService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 登录：账号 + 口令换取登录人信息。
 * 演示环境不签发令牌，前端把返回的账号作为 X-Operator 传给后续接口。
 */
@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AdminService adminService;

    @PostMapping("/login")
    public ApiResult<UserVO> login(@RequestBody Map<String, String> body) {
        return ApiResult.ok(adminService.login(body.get("account"), body.get("password")));
    }
}
