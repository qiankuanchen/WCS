package com.qingcang.wcs.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/** JWT 配置：密钥与有效期，可通过 application.yml 或环境变量覆盖 */
@Data
@Component
@ConfigurationProperties(prefix = "wcs.security.jwt")
public class JwtProperties {

    /** 签名密钥：HMAC-SHA256 要求至少 32 字节，生产环境务必用环境变量 JWT_SECRET 覆盖 */
    private String secret = "wcs-default-dev-secret-key-change-me-2026";

    /** 令牌有效期（分钟），默认 8 小时 */
    private long expireMinutes = 480;

    /** 签发者标识 */
    private String issuer = "wcs";
}
