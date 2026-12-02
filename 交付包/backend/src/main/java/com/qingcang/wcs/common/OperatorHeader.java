package com.qingcang.wcs.common;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;

/**
 * 操作人请求头解析。
 * HTTP 头只能安全承载 ASCII，前端用 encodeURIComponent 传递中文操作人，
 * 服务端在这里统一还原；编码非法时回退原值，避免请求头异常导致业务失败。
 */
public final class OperatorHeader {

    private static final String DEFAULT_OPERATOR = "system";

    private OperatorHeader() {
    }

    public static String decode(String raw) {
        if (raw == null || raw.isBlank()) {
            return DEFAULT_OPERATOR;
        }
        try {
            return URLDecoder.decode(raw, StandardCharsets.UTF_8).trim();
        } catch (IllegalArgumentException e) {
            return raw.trim();
        }
    }
}
