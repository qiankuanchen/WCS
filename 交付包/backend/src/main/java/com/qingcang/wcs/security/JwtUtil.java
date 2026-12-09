package com.qingcang.wcs.security;

import com.qingcang.wcs.config.JwtProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;

/**
 * JWT 签发与校验。
 * 载荷只放身份标识（账号 / 姓名 / 角色），不放权限明细——权限每次从库里查，避免令牌过期前权限变更失效。
 */
@Component
@RequiredArgsConstructor
public class JwtUtil {

    private final JwtProperties props;

    private SecretKey key() {
        byte[] bytes = props.getSecret().getBytes(StandardCharsets.UTF_8);
        if (bytes.length < 32) {
            throw new IllegalStateException("JWT 密钥至少需要 32 字节，当前 " + bytes.length + " 字节");
        }
        return Keys.hmacShaKeyFor(bytes);
    }

    /** 签发令牌 */
    public String issue(String account, String name, String roleCode) {
        Instant now = Instant.now();
        Instant exp = now.plusSeconds(props.getExpireMinutes() * 60);
        return Jwts.builder()
                .issuer(props.getIssuer())
                .subject(account)
                .claim("name", name)
                .claim("role", roleCode)
                .issuedAt(Date.from(now))
                .expiration(Date.from(exp))
                .signWith(key())
                .compact();
    }

    /** 解析令牌：签名错误 / 过期 / 格式非法一律返回 null，由过滤器决定是否放行 */
    public Claims parse(String token) {
        try {
            return Jwts.parser()
                    .verifyWith(key())
                    .requireIssuer(props.getIssuer())
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
        } catch (JwtException | IllegalArgumentException e) {
            return null;
        }
    }

    /** 有效期（秒），供前端安排刷新或提示 */
    public long expireSeconds() {
        return props.getExpireMinutes() * 60;
    }
}
