package com.qingcang.wcs.config;

import com.qingcang.wcs.security.PermInterceptor;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 前后端分离联调的跨域配置。
 * 开发期前端跑在 Vite(5173)，生产同域部署或由网关统一处理时，
 * 可把 allowedOriginPatterns 收窄为具体域名。
 * <p>
 * 同时注册按钮级接口鉴权拦截器（写操作 → 权限码，见 PermRules）。
 */
@Configuration
@RequiredArgsConstructor
public class CorsConfig implements WebMvcConfigurer {

    private final PermInterceptor permInterceptor;

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/**")
                // 本机（开发 / 预览同源代理）+ 私有网段（局域网分享时用 IP 直接访问）
                .allowedOriginPatterns(
                        "http://localhost:*",
                        "http://127.0.0.1:*",
                        "http://192.168.*.*:*",
                        "http://10.*.*.*:*",
                        "http://172.*.*.*:*")
                .allowedMethods("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS")
                .allowedHeaders("*")
                .allowCredentials(true)
                .maxAge(3600);
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(permInterceptor).addPathPatterns("/api/**");
    }
}
