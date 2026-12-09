package com.qingcang.wcs.realtime;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hivemq.client.mqtt.MqttClient;
import com.hivemq.client.mqtt.datatypes.MqttQos;
import com.hivemq.client.mqtt.mqtt3.Mqtt3AsyncClient;
import com.hivemq.embedded.EmbeddedHiveMQ;
import com.hivemq.embedded.EmbeddedHiveMQBuilder;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;

/**
 * MQTT 通道：内嵌 broker + 内部发布客户端。
 * <p>
 * 为什么内嵌：现场常见做法是 WCS 不负责运维 MQTT broker，但联调阶段又需要真实链路。
 * 内嵌 broker 随应用启停，上位机连本机 1883 端口即可订阅；正式环境可通过
 * {@code wcs.realtime.mqtt.enabled=false} 关掉，改连外部 broker（换 host/port 即可）。
 * <p>
 * 主题约定：{@code wcs/{topic}}，如 wcs/robot、wcs/task。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MqttChannel implements RealtimeChannel {

    private final ObjectMapper objectMapper;

    @Value("${wcs.realtime.mqtt.enabled:true}")
    private boolean enabled;

    @Value("${wcs.realtime.mqtt.port:1883}")
    private int port;

    @Value("${wcs.realtime.mqtt.host:0.0.0.0}")
    private String host;

    private EmbeddedHiveMQ broker;
    private Mqtt3AsyncClient client;
    private volatile boolean ready = false;

    @Override
    public String name() {
        return "mqtt";
    }

    @Override
    public boolean available() {
        return enabled && ready;
    }

    @PostConstruct
    public void start() {
        if (!enabled) {
            log.info("MQTT 通道已关闭（wcs.realtime.mqtt.enabled=false）");
            return;
        }
        try {
            broker = EmbeddedHiveMQBuilder.builder().build();
            broker.start().join();
            // 内部发布客户端连本机
            client = MqttClient.builder()
                    .useMqttVersion3()
                    .identifier("wcs-publisher")
                    .serverHost("127.0.0.1")
                    .serverPort(port)
                    .buildAsync();
            client.connect().join();
            ready = true;
            log.info("内嵌 MQTT broker 已启动，监听 {}:{}，主题前缀 wcs/", host, port);
        } catch (Exception e) {
            // broker 起不来不影响主业务，只降级为单通道推送
            ready = false;
            log.warn("内嵌 MQTT broker 启动失败，实时推送降级为仅 WebSocket：{}", e.getMessage());
        }
    }

    @Override
    public void publish(RealtimeMessage message) {
        String payload;
        try {
            payload = objectMapper.writeValueAsString(message);
        } catch (Exception e) {
            log.warn("MQTT 消息序列化失败 topic={}: {}", message.getTopic(), e.getMessage());
            return;
        }
        String topic = "wcs/" + message.getTopic();
        client.publishWith()
                .topic(topic)
                .payload(payload.getBytes(StandardCharsets.UTF_8))
                .qos(MqttQos.AT_LEAST_ONCE)
                .send()
                .whenComplete((r, e) -> {
                    if (e != null) {
                        log.debug("MQTT 发布失败 topic={}: {}", topic, e.getMessage());
                    }
                });
    }

    @PreDestroy
    public void stop() {
        try {
            if (client != null) {
                client.disconnect().join();
            }
        } catch (Exception ignored) {
            // 关闭失败无需处理
        }
        try {
            if (broker != null) {
                broker.stop().join();
            }
        } catch (Exception ignored) {
            // 关闭失败无需处理
        }
        ready = false;
    }
}
