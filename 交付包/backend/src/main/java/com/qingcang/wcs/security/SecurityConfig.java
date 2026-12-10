package com.qingcang.wcs.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.qingcang.wcs.common.ApiResult;
import com.qingcang.wcs.common.ErrCode;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;

/**
 * 安全配置：无状态 JWT 鉴权。
 * <p>
 * 放行：登录、WebSocket 握手、MQTT 端口探测（不经 HTTP）、健康检查。
 * 其余 /api/** 一律要求有效 JWT，未认证返回 401 + 统一 JSON 包体（与前端拦截器约定一致）。
 * <p>
 * 说明：本类只负责「必须登录」；按钮级写操作鉴权由 {@link PermInterceptor}
 * 按 {@link PermRules} 的接口→权限码映射执行（系统管理员内置全量，直接放行）。
 */
@Configuration
@EnableWebSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final JwtAuthFilter jwtAuthFilter;
    private final ObjectMapper objectMapper;

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
                .csrf(csrf -> csrf.disable())
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .requestMatchers("/api/v1/auth/login").permitAll()
                        // WebSocket 握手与 SockJS 信息端点
                        .requestMatchers("/ws/**").permitAll()
                        // 统一异常 / 错误页不拦，避免异常被二次包装成 401
                        .requestMatchers("/error").permitAll()
                        .anyRequest().authenticated()
                )
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint((req, resp, e) ->
                                writeJson(resp, HttpServletResponse.SC_UNAUTHORIZED,
                                        ErrCode.NO_PERMISSION, "未登录或登录已过期，请重新登录"))
                        .accessDeniedHandler((req, resp, e) ->
                                writeJson(resp, HttpServletResponse.SC_FORBIDDEN,
                                        ErrCode.NO_PERMISSION, "没有访问该资源的权限"))
                )
                .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    private void writeJson(HttpServletResponse resp, int status, int code, String msg) throws java.io.IOException {
        resp.setStatus(status);
        resp.setContentType(MediaType.APPLICATION_JSON_VALUE);
        resp.setCharacterEncoding("UTF-8");
        resp.getWriter().write(objectMapper.writeValueAsString(ApiResult.fail(code, msg)));
    }

    /** 与 CorsConfig 保持一致：本机 + 私有网段，允许携带 Authorization 头 */
    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration cfg = new CorsConfiguration();
        cfg.setAllowedOriginPatterns(List.of(
                "http://localhost:*", "http://127.0.0.1:*",
                "http://192.168.*.*:*", "http://10.*.*.*:*", "http://172.*.*.*:*"));
        cfg.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        cfg.setAllowedHeaders(List.of("*"));
        cfg.setAllowCredentials(true);
        cfg.setMaxAge(3600L);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", cfg);
        return source;
    }
}
