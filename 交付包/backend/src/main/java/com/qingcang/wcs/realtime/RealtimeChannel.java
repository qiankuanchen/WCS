package com.qingcang.wcs.realtime;

/**
 * 实时推送通道抽象：一条消息同时可能走 WebSocket（对前端）与 MQTT（对上位机）。
 * 两个实现各自独立，任一通道异常不影响另一个，也不影响主业务流程。
 */
public interface RealtimeChannel {

    /** 通道名，用于日志与健康检查 */
    String name();

    /** 是否可用（如 MQTT broker 被关闭时应返回 false） */
    boolean available();

    /** 推送一条消息；实现内部必须吞掉异常，不能把推送失败传给业务调用方 */
    void publish(RealtimeMessage message);
}
