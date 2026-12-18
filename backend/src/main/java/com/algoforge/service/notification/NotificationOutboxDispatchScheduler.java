package com.algoforge.service.notification;

import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Optional polling trigger for {@link NotificationOutboxDispatcher}.
 * Disabled by default in tests and dormant unless {@code algoforge.notifications.dispatch.scheduler-enabled=true}.
 * Prevents overlapping runs within one JVM process via {@link AtomicBoolean} exclusion while
 * cross-process exclusion relies on MySQL {@code FOR UPDATE SKIP LOCKED}.
 */
@Component
@ConditionalOnProperty(
    prefix = "algoforge.notifications.dispatch",
    name = "scheduler-enabled",
    havingValue = "true",
    matchIfMissing = false
)
public class NotificationOutboxDispatchScheduler {

    private final NotificationOutboxDispatcher dispatcher;
    private final AtomicBoolean inProgress = new AtomicBoolean(false);

    public NotificationOutboxDispatchScheduler(NotificationOutboxDispatcher dispatcher) {
        this.dispatcher = dispatcher;
    }

    @Scheduled(fixedDelayString = "${algoforge.notifications.dispatch.poll-interval-ms:2000}")
    public void pollAndDispatch() {
        if (!inProgress.compareAndSet(false, true)) {
            return;
        }
        try {
            dispatcher.dispatchPendingBatch();
        } finally {
            inProgress.set(false);
        }
    }
}
