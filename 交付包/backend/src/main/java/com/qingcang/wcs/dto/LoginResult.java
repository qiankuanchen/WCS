package com.qingcang.wcs.dto;

import lombok.Data;

/** 登录结果：登录人信息 + 访问令牌 */
@Data
public class LoginResult {

    /** JWT 访问令牌，后续请求放在 Authorization: Bearer &lt;token&gt; */
    private String token;

    /** 令牌有效期（秒） */
    private long expiresIn;

    /** 登录人信息（与原 UserVO 结构一致，前端可直接复用） */
    private UserVO user;
}
