package com.algoforge.service.notification.websocket;

import com.algoforge.enums.NotificationCategory;
import com.algoforge.service.notification.dto.NotificationDtos.NotificationResponse;
import java.time.Instant;
import java.util.UUID;

/**
 * Bounded, sanitized STOMP payload pushed to {@code /user/queue/notifications}.
 * Carries stable {@code notificationId} and {@code deduplicationKey} for client deduplication
 * under at-least-once WebSocket delivery, without exposing secrets or internal surrogate keys.
 */
public record WebSocketNotificationMessage(
    UUID notificationId,
    String deduplicationKey,
    String templateCode,
    NotificationCategory category,
    String eventSource,
    String title,
    String message,
    String correlationId,
    UUID strategyVersionUuid,
    UUID orderUuid,
    UUID paperTradingSessionUuid,
    UUID paperOrderUuid,
    UUID riskEventUuid,
    Instant createdAtUtc
) {

    public static final int MAX_BODY_CHARS = 2000;

    public static WebSocketNotificationMessage from(NotificationResponse response) {
        String dedupKey = (response.idempotencyKey() != null && !response.idempotencyKey().isBlank())
            ? response.idempotencyKey()
            : response.externalUuid().toString();
        String boundedMessage = response.message() == null
            ? ""
            : (response.message().length() <= MAX_BODY_CHARS
                ? response.message()
                : response.message().substring(0, MAX_BODY_CHARS));

        return new WebSocketNotificationMessage(
            response.externalUuid(),
            dedupKey,
            response.templateCode(),
            response.category(),
            response.eventSource(),
            response.title(),
            boundedMessage,
            response.correlationId(),
            response.strategyVersionUuid(),
            response.orderUuid(),
            response.paperTradingSessionUuid(),
            response.paperOrderUuid(),
            response.riskEventUuid(),
            response.createdAtUtc()
        );
    }
}
