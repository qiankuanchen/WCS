package com.qingcang.wcs.realtime;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;

/**
 * WebSocket(STOMP) 通道：推给浏览器。
 * 前端连 /ws（SockJS 兼容）后订阅 /topic/{robot|task|robot-task|alert} 即可收到增量更新。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WebSocketChannel implements RealtimeChannel {

    private final SimpMessagingTemplate messagingTemplate;
    private final ObjectMapper objectMapper;

    @Value("${wcs.realtime.ws-enabled:true}")
    private boolean enabled;

    @Override
    public String name() {
        return "websocket";
    }

    @Override
    public boolean available() {
        return enabled;
    }

    @Override
    public void publish(RealtimeMessage message) {
        try {
            // 用 JSON 字符串下发，前端统一 JSON.parse，避免 STOMP 内容协商差异
            String body = objectMapper.writeValueAsString(message);
            messagingTemplate.convertAndSend("/topic/" + message.getTopic(), body);
        } catch (Exception e) {
            log.warn("WebSocket 推送失败 topic={}: {}", message.getTopic(), e.getMessage());
        }
    }
}
