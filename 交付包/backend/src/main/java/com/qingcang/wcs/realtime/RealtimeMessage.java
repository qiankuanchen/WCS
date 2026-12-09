package com.qingcang.wcs.realtime;

/**
 * 实时消息载体：一次业务状态变更，同时推给前端（WebSocket）与上位机（MQTT）。
 * <p>
 * topic 采用固定分域，避免业务方随意拼 topic 造成订阅混乱：
 * <ul>
 *   <li>{@link #TOPIC_ROBOT}：机器人运行态/作业态变化</li>
 *   <li>{@link #TOPIC_TASK}：任务池状态变化</li>
 *   <li>{@link #TOPIC_ROBOT_TASK}：机器人任务（派车/执行）变化</li>
 *   <li>{@link #TOPIC_ALERT}：告警消息</li>
 * </ul>
 */
public class RealtimeMessage {

    public static final String TOPIC_ROBOT = "robot";
    public static final String TOPIC_TASK = "task";
    public static final String TOPIC_ROBOT_TASK = "robot-task";
    public static final String TOPIC_ALERT = "alert";

    /** 分域 topic，前端订阅 /topic/{topic}，MQTT 主题为 wcs/{topic} */
    private String topic;

    /** 事件类型：created / updated / deleted / status-changed 等 */
    private String event;

    /** 业务主键（机器人编码 / 任务号等） */
    private String key;

    /** 数据载荷，序列化为 JSON */
    private Object payload;

    /** 发生时间（毫秒时间戳） */
    private long timestamp = System.currentTimeMillis();

    public RealtimeMessage() {
    }

    public RealtimeMessage(String topic, String event, String key, Object payload) {
        this.topic = topic;
        this.event = event;
        this.key = key;
        this.payload = payload;
    }

    public String getTopic() {
        return topic;
    }

    public void setTopic(String topic) {
        this.topic = topic;
    }

    public String getEvent() {
        return event;
    }

    public void setEvent(String event) {
        this.event = event;
    }

    public String getKey() {
        return key;
    }

    public void setKey(String key) {
        this.key = key;
    }

    public Object getPayload() {
        return payload;
    }

    public void setPayload(Object payload) {
        this.payload = payload;
    }

    public long getTimestamp() {
        return timestamp;
    }

    public void setTimestamp(long timestamp) {
        this.timestamp = timestamp;
    }
}
