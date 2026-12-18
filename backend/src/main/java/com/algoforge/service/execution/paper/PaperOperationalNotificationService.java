package com.algoforge.service.execution.paper;

import com.algoforge.common.api.PagedData;
import com.algoforge.common.exception.UnauthorizedOperationException;
import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.entity.NotificationEntity;
import com.algoforge.entity.PaperNotificationDispatchEntity;
import com.algoforge.entity.UserEntity;
import com.algoforge.enums.NotificationCategory;
import com.algoforge.enums.OperationalAlertSeverity;
import com.algoforge.enums.OperationalDispatchStatus;
import com.algoforge.enums.OperationalNotificationChannel;
import com.algoforge.repository.NotificationRepository;
import com.algoforge.repository.PaperNotificationDispatchRepository;
import com.algoforge.repository.UserRepository;
import com.algoforge.service.execution.paper.dto.PaperOperationsDtos.PaperOperationalAlertDispatchResponse;
import com.algoforge.service.notification.NotificationService;
import com.algoforge.service.notification.dto.NotificationDtos.CreateNotificationCommand;
import com.algoforge.service.notification.dto.NotificationDtos.NotificationResponse;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Workstream G: Operational alert emitter strictly enforcing the approved AlgoForge notification
 * policy: persisted In-App notifications paired with authenticated WebSocket delivery via the
 * {@code NOTIFICATION_DISPATCH} outbox. Email, Browser Push, and Telegram are strictly disabled.
 */
@Service
public class PaperOperationalNotificationService {

    private final NotificationService notificationService;
    private final NotificationRepository notificationRepository;
    private final PaperNotificationDispatchRepository dispatchRepository;
    private final UserRepository userRepository;
    private final Clock utcClock;

    public PaperOperationalNotificationService(
        NotificationService notificationService,
        NotificationRepository notificationRepository,
        PaperNotificationDispatchRepository dispatchRepository,
        UserRepository userRepository,
        Clock utcClock
    ) {
        this.notificationService = notificationService;
        this.notificationRepository = notificationRepository;
        this.dispatchRepository = dispatchRepository;
        this.userRepository = userRepository;
        this.utcClock = utcClock;
    }

    @Transactional
    public List<PaperOperationalAlertDispatchResponse> emitOperationalAlert(
        Long recipientUserId,
        String templateCode,
        OperationalAlertSeverity severity,
        String eventSource,
        String customTitle,
        String customMessage,
        Map<String, Object> metadata,
        String baseIdempotencyKey,
        String correlationId,
        UUID strategyVersionUuid,
        UUID paperSessionUuid,
        UUID paperOrderUuid
    ) {
        Instant nowUtc = utcClock.instant();
        String corrId = PaperTradingSupport.resolveCorrelationId(correlationId);
        NotificationCategory category = toNotificationCategory(severity);

        Map<String, Object> enrichedMeta = new LinkedHashMap<>();
        if (metadata != null) {
            enrichedMeta.putAll(metadata);
        }
        enrichedMeta.put("operationalSeverity", severity.name());
        enrichedMeta.put("simulation", true);
        enrichedMeta.put("supportedChannels", List.of("IN_APP", "WEBSOCKET"));

        NotificationResponse created = notificationService.createNotification(new CreateNotificationCommand(
            recipientUserId,
            templateCode,
            category,
            eventSource,
            customTitle,
            customMessage,
            null,
            enrichedMeta,
            "paper-ops:" + baseIdempotencyKey,
            corrId,
            strategyVersionUuid,
            null,
            paperSessionUuid,
            paperOrderUuid,
            null
        ));

        NotificationEntity notifEntity = notificationRepository.findByExternalUuid(created.externalUuid())
            .orElseThrow();
        UserEntity user = userRepository.findById(recipientUserId).orElseThrow();

        // Only persisted In-App notifications (delivered to WebSocket via NOTIFICATION_DISPATCH outbox)
        // are supported. Never emit synthetic EMAIL, BROWSER push, or Telegram rows.
        String channelKey = "pnd:IN_APP:" + baseIdempotencyKey;
        var existingOpt = dispatchRepository.findByIdempotencyKey(channelKey);
        if (existingOpt.isPresent()) {
            return List.of(toResponse(existingOpt.get()));
        }
        PaperNotificationDispatchEntity dispatch = new PaperNotificationDispatchEntity();
        dispatch.setExternalUuid(UuidV7Generator.generate());
        dispatch.setNotification(notifEntity);
        dispatch.setUser(user);
        dispatch.setChannel(OperationalNotificationChannel.IN_APP);
        dispatch.setSeverity(severity);
        dispatch.setDispatchStatus(OperationalDispatchStatus.DELIVERED);
        dispatch.setIdempotencyKey(channelKey);
        dispatch.setCorrelationId(corrId);
        dispatch.setRecipientTarget(user.getUsername());
        dispatch.setDetail("Persisted In-App alert (" + severity + ") stored & queued on NOTIFICATION_DISPATCH WebSocket outbox.");
        dispatch.setDispatchedAtUtc(nowUtc);
        return List.of(toResponse(dispatchRepository.saveAndFlush(dispatch)));
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAnyAuthority('PAPER_READ','AUDIT_READ')")
    public PagedData<PaperOperationalAlertDispatchResponse> listRecentDispatches(Long userId, int page, int size) {
        Long authUserId = PaperTradingSupport.resolveAuthenticatedUserId();
        boolean hasAuditRead = PaperTradingSupport.resolveEffectiveAuditRead(true);
        if (authUserId == null) {
            throw new UnauthorizedOperationException(
                "UNAUTHENTICATED",
                "Authenticated user context is required to read paper alert dispatches."
            );
        }
        if (!hasAuditRead && (userId == null || !authUserId.equals(userId))) {
            throw new UnauthorizedOperationException(
                "PAPER_ACCESS_DENIED",
                "You do not have permission to view another user's operational alert dispatches."
            );
        }
        Page<PaperNotificationDispatchEntity> p = dispatchRepository.findByUser_IdOrderByDispatchedAtUtcDescIdDesc(
            userId, PageRequest.of(page, Math.min(Math.max(1, size), 100))
        );
        return PagedData.fromPage(p, PaperOperationalNotificationService::toResponse);
    }

    private static NotificationCategory toNotificationCategory(OperationalAlertSeverity severity) {
        return switch (severity) {
            case CRITICAL -> NotificationCategory.CRITICAL;
            case HIGH, WARNING -> NotificationCategory.WARNING;
            case INFO -> NotificationCategory.INFORMATIONAL;
        };
    }

    private static PaperOperationalAlertDispatchResponse toResponse(PaperNotificationDispatchEntity d) {
        return new PaperOperationalAlertDispatchResponse(
            d.getExternalUuid().toString(),
            d.getNotification().getExternalUuid().toString(),
            d.getChannel(),
            d.getSeverity(),
            d.getDispatchStatus(),
            d.getCorrelationId(),
            d.getDetail(),
            d.getDispatchedAtUtc()
        );
    }
}
