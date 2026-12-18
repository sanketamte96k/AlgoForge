package com.algoforge.service.notification.dto;

import com.algoforge.enums.NotificationCategory;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/** Immutable DTOs and commands for Phase 16.4.2.9 notification persistence and core services. */
public final class NotificationDtos {

    private NotificationDtos() {
    }

    public record RenderedNotificationContent(
        String templateCode,
        NotificationCategory category,
        String title,
        String message
    ) {
    }

    public record NotificationPreferenceUpsertRequest(
        Boolean inAppEnabled,
        Boolean websocketToastEnabled,
        NotificationCategory minSeverity,
        Instant muteUntilUtc
    ) {
    }

    public record NotificationPreferenceResponse(
        String eventSource,
        boolean inAppEnabled,
        boolean websocketToastEnabled,
        NotificationCategory minSeverity,
        Instant muteUntilUtc,
        boolean currentlyMuted,
        Instant createdAtUtc,
        Instant updatedAtUtc
    ) {
    }

    public record NotificationDeliveryEligibility(
        boolean inAppAllowed,
        boolean websocketToastAllowed,
        boolean muted,
        NotificationCategory effectiveMinSeverity
    ) {
    }

    public record CreateNotificationCommand(
        Long recipientUserId,
        String templateCode,
        NotificationCategory categoryOverride,
        String eventSource,
        String titleOverride,
        String messageOverride,
        Map<String, ?> templateParameters,
        Map<String, ?> metadata,
        String idempotencyKey,
        String correlationId,
        UUID strategyVersionUuid,
        UUID liveOrderUuid,
        UUID paperTradingSessionUuid,
        UUID paperOrderUuid,
        UUID riskEventUuid
    ) {
    }

    public record NotificationResponse(
        UUID externalUuid,
        UUID userExternalUuid,
        String templateCode,
        NotificationCategory category,
        String eventSource,
        String title,
        String message,
        String metadataJson,
        boolean isRead,
        Instant readAtUtc,
        Instant deletedAtUtc,
        String idempotencyKey,
        String correlationId,
        UUID strategyVersionUuid,
        UUID orderUuid,
        UUID paperTradingSessionUuid,
        UUID paperOrderUuid,
        UUID riskEventUuid,
        Instant createdAtUtc
    ) {
    }

    public record NotificationUnreadCountResponse(long unreadCount) {
    }
}
