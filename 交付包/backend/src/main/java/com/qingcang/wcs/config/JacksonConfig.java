package com.qingcang.wcs.config;

import com.fasterxml.jackson.databind.DeserializationFeature;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Jackson 反序列化口径。
 * <p>
 * 关闭「小数静默转整数」：Java 的 Integer 字段收到 40.5 时，Jackson 默认会截断成 40，
 * 把「填错了」伪装成「填对了」。参数类数值（电量、时长、次数等）都应该是正整数，
 * 这里直接让这类请求失败，由全局异常处理返回「请求体格式不正确」。
 * <p>
 * 用代码而非 yml 配置：spring.jackson.deserialization.accept-float-as-int 在
 * 热重载场景下不一定会重新绑定，写在 Bean 里每次启动都确定生效。
 */
@Configuration
public class JacksonConfig {

    @Bean
    public Jackson2ObjectMapperBuilderCustomizer strictIntegers() {
        return builder -> builder.featuresToDisable(DeserializationFeature.ACCEPT_FLOAT_AS_INT);
    }
}
