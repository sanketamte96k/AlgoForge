package com.algoforge.service.notification.websocket;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;

/**
 * Authenticated STOMP acknowledgment frame payload sent by a subscribed client to
 * {@code /app/notifications/ack}. Never accepts a client-supplied user ID.
 */
public record NotificationAckRequest(
    @NotNull(message = "notificationId is required.")
    UUID notificationId
) {
}
