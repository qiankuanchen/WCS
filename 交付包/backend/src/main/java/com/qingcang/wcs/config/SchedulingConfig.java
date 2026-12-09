package com.qingcang.wcs.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

/**
 * 定时调度基础设施：开启 @Scheduled，并给出独立线程池。
 * 独立线程池避免调度任务与 Web 请求线程互相拖累；单线程足够（调度本身串行更安全）。
 */
@Configuration
@EnableScheduling
public class SchedulingConfig {

    @Bean
    public ThreadPoolTaskScheduler taskScheduler() {
        ThreadPoolTaskScheduler s = new ThreadPoolTaskScheduler();
        s.setPoolSize(2);
        s.setThreadNamePrefix("wcs-sched-");
        s.setWaitForTasksToCompleteOnShutdown(true);
        s.setAwaitTerminationSeconds(10);
        s.setErrorHandler(t -> {
            // 单个任务异常不终止后续调度
            org.slf4j.LoggerFactory.getLogger("wcs-sched")
                    .warn("定时任务异常：{}", t.getMessage());
        });
        return s;
    }
}
