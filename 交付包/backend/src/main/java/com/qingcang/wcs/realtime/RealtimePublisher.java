package com.qingcang.wcs.realtime;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 实时消息发布入口：业务代码只调这里，不关心底下有几个通道。
 * <p>
 * 设计约束：
 * <ul>
 *   <li>推送失败绝不影响业务：所有异常在此吞掉并只记日志</li>
 *   <li>通道可插拔：新增通道只要实现 {@link RealtimeChannel} 即为 Spring Bean</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RealtimePublisher {

    private final List<RealtimeChannel> channels;

    /** 推送一条消息到所有可用通道 */
    public void publish(RealtimeMessage message) {
        if (message == null || message.getTopic() == null) {
            return;
        }
        for (RealtimeChannel ch : channels) {
            try {
                if (ch.available()) {
                    ch.publish(message);
                }
            } catch (Exception e) {
                // 单个通道异常不影响其它通道，更不影响业务
                log.warn("实时推送失败 channel={} topic={} key={}: {}",
                        ch.name(), message.getTopic(), message.getKey(), e.getMessage());
            }
        }
    }

    /** 便捷方法：机器人状态变化 */
    public void robotChanged(String event, String robotCode, Object payload) {
        publish(new RealtimeMessage(RealtimeMessage.TOPIC_ROBOT, event, robotCode, payload));
    }

    /** 便捷方法：任务池状态变化 */
    public void taskChanged(String event, String taskNo, Object payload) {
        publish(new RealtimeMessage(RealtimeMessage.TOPIC_TASK, event, taskNo, payload));
    }

    /** 便捷方法：机器人任务（派车/执行）变化 */
    public void robotTaskChanged(String event, String taskNo, Object payload) {
        publish(new RealtimeMessage(RealtimeMessage.TOPIC_ROBOT_TASK, event, taskNo, payload));
    }

    /** 便捷方法：告警 */
    public void alert(String event, String deviceCode, Object payload) {
        publish(new RealtimeMessage(RealtimeMessage.TOPIC_ALERT, event, deviceCode, payload));
    }
}
