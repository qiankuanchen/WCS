package com.qingcang.wcs.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;

/**
 * WebSocket(STOMP) 配置：前端连 /ws，订阅 /topic/** 接收实时推送。
 * <p>
 * 不带 SockJS —— 现代浏览器原生支持 WebSocket，去掉 SockJS 可少一个前端依赖；
 * 若现场浏览器较老，把 withSockJS() 加回来即可。
 */
@Configuration
@EnableWebSocketMessageBroker
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

    @Value("${wcs.realtime.ws-endpoint:/ws}")
    private String endpoint;

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        // 服务端下发前缀
        registry.enableSimpleBroker("/topic");
        // 客户端上行前缀（当前无上行需求，预留）
        registry.setApplicationDestinationPrefixes("/app");
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        registry.addEndpoint(endpoint)
                .setAllowedOriginPatterns(
                        "http://localhost:*", "http://127.0.0.1:*",
                        "http://192.168.*.*:*", "http://10.*.*.*:*", "http://172.*.*.*:*");
    }
}
