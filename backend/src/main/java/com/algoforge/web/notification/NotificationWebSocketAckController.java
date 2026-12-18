package com.algoforge.web.notification;

import com.algoforge.service.notification.websocket.NotificationAckRequest;
import com.algoforge.service.notification.websocket.NotificationAcknowledgmentService;
import com.algoforge.service.notification.websocket.StompNotificationPrincipal;
import jakarta.validation.Valid;
import java.security.Principal;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Controller;

/**
 * Authenticated STOMP endpoint accepting owner-only notification delivery acknowledgments at
 * {@code /app/notifications/ack}. Never exposes client-triggered notification broadcast or send.
 */
@Controller
@ConditionalOnProperty(
    prefix = "algoforge.notifications.websocket",
    name = "enabled",
    havingValue = "true",
    matchIfMissing = false
)
public class NotificationWebSocketAckController {

    private final NotificationAcknowledgmentService acknowledgmentService;

    public NotificationWebSocketAckController(NotificationAcknowledgmentService acknowledgmentService) {
        this.acknowledgmentService = acknowledgmentService;
    }

    @MessageMapping("/notifications/ack")
    public void acknowledgeNotification(
        @Valid @Payload NotificationAckRequest request,
        Principal principal
    ) {
        if (!(principal instanceof StompNotificationPrincipal stompPrincipal)) {
            throw new AccessDeniedException("Authenticated WebSocket principal is required to acknowledge.");
        }
        acknowledgmentService.recordClientAck(
            stompPrincipal.userId(),
            stompPrincipal.sessionJti(),
            request.notificationId()
        );
    }
}
