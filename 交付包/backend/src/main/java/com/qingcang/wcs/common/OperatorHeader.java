package com.qingcang.wcs.common;

import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;

/**
 * 操作人解析。
 * <p>
 * 优先取 JWT 认证后的身份（SecurityContext），<b>忽略客户端自报的 X-Operator</b>，
 * 防止伪造请求头冒充他人操作——这是接入 Spring Security 后的关键安全点。
 * <p>
 * 回退顺序：
 * 1. SecurityContext 中的已认证账号
 * 2. X-Operator 请求头（兼容：定时任务、内部调用、未启用鉴权的场景）
 * 3. 固定值 system
 */
public final class OperatorHeader {

    private static final String DEFAULT_OPERATOR = "system";

    private OperatorHeader() {
    }

    public static String decode(String raw) {
        // 1) JWT 身份优先，且必须是已认证（非匿名）
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && !(auth instanceof AnonymousAuthenticationToken)) {
            String name = auth.getName();
            if (name != null && !name.isBlank() && !"anonymousUser".equals(name)) {
                return name;
            }
        }
        // 2) 回退到请求头（内部/异步调用场景）
        if (raw == null || raw.isBlank()) {
            return DEFAULT_OPERATOR;
        }
        try {
            return URLDecoder.decode(raw, StandardCharsets.UTF_8).trim();
        } catch (IllegalArgumentException e) {
            return raw.trim();
        }
    }

    /** 当前登录账号；未登录返回 null（供审计与调度引擎判断发起方） */
    public static String currentAccount() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth instanceof AnonymousAuthenticationToken) {
            return null;
        }
        return auth.getName();
    }
}
