package com.algoforge.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Registers {@link NotificationDispatchProperties} unconditionally and activates background
 * scheduling only when {@code algoforge.notifications.dispatch.scheduler-enabled=true}.
 */
@Configuration
@EnableConfigurationProperties({
    NotificationDispatchProperties.class,
    WebSocketNotificationProperties.class
})
public class NotificationDispatchSchedulingConfig {

    @Configuration
    @EnableScheduling
    @ConditionalOnProperty(
        prefix = "algoforge.notifications.dispatch",
        name = "scheduler-enabled",
        havingValue = "true",
        matchIfMissing = false
    )
    static class SchedulerActivation {
    }
}
