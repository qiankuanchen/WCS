package com.qingcang.wcs.dispatch;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 定时调度触发器：按固定间隔触发 {@link DispatchEngine#runOnce}。
 * <p>
 * 是否真正派车由 DispatchEngine 内部开关决定（库里策略 + 配置双控），
 * 这里只负责"按周期敲门"，避免把节奏与业务判断混在一起。
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "wcs.dispatch.scheduler-enabled", havingValue = "true", matchIfMissing = true)
public class DispatchScheduler {

    private final DispatchEngine engine;

    @Scheduled(fixedDelayString = "${wcs.dispatch.interval-ms:15000}", initialDelay = 20000)
    public void tick() {
        try {
            engine.runOnce("auto", "scheduler");
        } catch (Exception e) {
            // runOnce 内部已落失败记录，这里只兜底防止调度线程被异常终止
            log.warn("调度轮次异常：{}", e.getMessage());
        }
    }
}
