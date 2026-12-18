package com.algoforge.service.notification;

import com.algoforge.service.notification.dto.NotificationDtos.NotificationDeliveryEligibility;
import com.algoforge.service.notification.dto.NotificationDtos.NotificationResponse;
import org.springframework.stereotype.Component;

/**
 * Default Phase 16.4.2.9.2.5 transport boundary while WebSocket delivery is disabled.
 * Never claims false {@code DELIVERED} status and preserves persistent in-app inbox notifications.
 */
@Component
public class UnavailableWebSocketNotificationTransport implements NotificationDeliveryTransport {

    public static final String OFFLINE_DETAIL =
        "WebSocket delivery transport is not enabled in this phase; notification remains available in inbox.";

    @Override
    public NotificationDeliveryResult deliver(
        NotificationResponse notification,
        NotificationDeliveryEligibility eligibility
    ) {
        return NotificationDeliveryResult.transportUnavailable(OFFLINE_DETAIL);
    }
}
