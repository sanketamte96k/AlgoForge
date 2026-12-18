package com.algoforge.service.notification.websocket;

import com.algoforge.config.WebSocketNotificationProperties;
import com.algoforge.service.notification.NotificationDeliveryTransport;
import com.algoforge.service.notification.dto.NotificationDtos.NotificationDeliveryEligibility;
import com.algoforge.service.notification.dto.NotificationDtos.NotificationResponse;
import com.algoforge.service.notification.websocket.WebSocketNotificationSessionRegistry.RegisteredWsSession;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Primary;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;

/**
 * Real-time STOMP WebSocket implementation of {@link NotificationDeliveryTransport} active
 * only when {@code algoforge.notifications.websocket.enabled=true}. Pushes bounded messages
 * strictly to verified sessions on {@code /user/queue/notifications} and explicitly separates
 * transport acceptance ({@code TRANSPORT_ACCEPTED_AWAITING_ACK}) from client acknowledgment.
 */
@Primary
@Component
@ConditionalOnProperty(
    prefix = "algoforge.notifications.websocket",
    name = "enabled",
    havingValue = "true",
    matchIfMissing = false
)
public class WebSocketNotificationTransport implements NotificationDeliveryTransport {

    public static final String USER_QUEUE_DESTINATION = "/queue/notifications";
    public static final String NO_ACTIVE_SESSION_DETAIL =
        "No active authenticated WebSocket session; notification remains persisted in inbox.";

    private final SimpMessagingTemplate messagingTemplate;
    private final WebSocketNotificationSessionRegistry sessionRegistry;
    private final WebSocketNotificationProperties properties;

    public WebSocketNotificationTransport(
        SimpMessagingTemplate messagingTemplate,
        WebSocketNotificationSessionRegistry sessionRegistry,
        WebSocketNotificationProperties properties
    ) {
        this.messagingTemplate = messagingTemplate;
        this.sessionRegistry = sessionRegistry;
        this.properties = properties;
    }

    @Override
    public NotificationDeliveryResult deliver(
        NotificationResponse notification,
        NotificationDeliveryEligibility eligibility
    ) {
        if (notification == null || notification.userExternalUuid() == null || eligibility == null) {
            return NotificationDeliveryResult.retryableFailure("Invalid notification dispatch payload.");
        }
        if (!eligibility.inAppAllowed() || !eligibility.websocketToastAllowed()) {
            return NotificationDeliveryResult.transportUnavailable(
                "WebSocket toast delivery suppressed by user notification preference."
            );
        }

        // Resolve owner user ID safely via registry sessions linked to userExternalUuid
        List<RegisteredWsSession> activeSessions = sessionRegistry.findActiveValidSessionsForUser(
            resolveUserIdFromSessions(notification.userExternalUuid())
        );
        if (activeSessions.isEmpty()) {
            return NotificationDeliveryResult.transportUnavailable(NO_ACTIVE_SESSION_DETAIL);
        }

        WebSocketNotificationMessage payload = WebSocketNotificationMessage.from(notification);
        try {
            messagingTemplate.convertAndSendToUser(
                notification.userExternalUuid().toString(),
                USER_QUEUE_DESTINATION,
                payload
            );
        } catch (MessagingException ex) {
            return NotificationDeliveryResult.retryableFailure(
                "STOMP broker rejected notification dispatch: " + ex.getClass().getSimpleName()
            );
        }

        String primarySessionJti = activeSessions.get(0).sessionJti();
        if (properties.isRequireClientAck()) {
            return NotificationDeliveryResult.acceptedAwaitingAck(
                "Dispatched STOMP frame to " + activeSessions.size() + " active session(s); awaiting client ACK.",
                primarySessionJti
            );
        }
        return NotificationDeliveryResult.delivered(
            "Dispatched STOMP frame to " + activeSessions.size() + " active session(s)."
        );
    }

    private Long resolveUserIdFromSessions(java.util.UUID userExternalUuid) {
        // Session registry stores userId -> check active sessions; add helper on registry for direct UUID lookup.
        return sessionRegistry.findUserIdByExternalUuid(userExternalUuid).orElse(null);
    }
}
