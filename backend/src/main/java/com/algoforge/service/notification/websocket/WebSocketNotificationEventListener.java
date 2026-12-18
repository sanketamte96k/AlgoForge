package com.algoforge.service.notification.websocket;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;

/**
 * Backup WebSocket disconnect listener ensuring abrupt client disconnects purge active
 * tracking entries immediately in {@link WebSocketNotificationSessionRegistry}.
 */
@Component
@ConditionalOnProperty(
    prefix = "algoforge.notifications.websocket",
    name = "enabled",
    havingValue = "true",
    matchIfMissing = false
)
public class WebSocketNotificationEventListener {

    private final WebSocketNotificationSessionRegistry sessionRegistry;

    public WebSocketNotificationEventListener(WebSocketNotificationSessionRegistry sessionRegistry) {
        this.sessionRegistry = sessionRegistry;
    }

    @EventListener
    public void handleSessionDisconnect(SessionDisconnectEvent event) {
        if (event != null && event.getSessionId() != null) {
            sessionRegistry.unregisterSession(event.getSessionId());
            sessionRegistry.unbindRawSession(event.getSessionId());
        }
    }
}
