package com.algoforge.service.notification;

import com.algoforge.config.NotificationDispatchProperties;
import com.algoforge.entity.NotificationDeliveryAttemptEntity;
import com.algoforge.entity.NotificationEntity;
import com.algoforge.entity.OutboxEventEntity;
import com.algoforge.entity.UserSessionEntity;
import com.algoforge.enums.NotificationDeliveryChannel;
import com.algoforge.enums.NotificationDeliveryStatus;
import com.algoforge.enums.OutboxPublishStatus;
import com.algoforge.enums.SystemEventSeverity;
import com.algoforge.repository.NotificationDeliveryAttemptRepository;
import com.algoforge.repository.NotificationRepository;
import com.algoforge.repository.OutboxEventRepository;
import com.algoforge.repository.UserSessionRepository;
import com.algoforge.service.audit.SystemMonitoringService;
import com.algoforge.service.audit.dto.AuditAndMonitoringDtos.RecordSystemEventCommand;
import com.algoforge.service.notification.NotificationDeliveryTransport.NotificationDeliveryOutcome;
import com.algoforge.service.notification.NotificationDeliveryTransport.NotificationDeliveryResult;
import com.algoforge.service.notification.dto.NotificationDtos.NotificationDeliveryEligibility;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Isolated aggregate-scoped dispatcher claiming exclusively {@code NOTIFICATION_DISPATCH}
 * rows from {@code outbox_events} via {@code FOR UPDATE SKIP LOCKED}. Never scans or mutates
 * {@code RISK_RESERVATION}, {@code EMERGENCY_EXECUTION_CONTROL}, {@code PAPER_ORDER_RECOVERY},
 * or {@code PAPER_FILL_IDEMPOTENCY}.
 */
@Service
public class NotificationOutboxDispatcher {

    private static final int MAX_ERROR_DETAIL_LENGTH = 255;
    private static final int MAX_ATTEMPT_BYTE = Byte.MAX_VALUE; // 127 (TINYINT UNSIGNED)
    private static final EnumSet<NotificationDeliveryStatus> TERMINAL_DELIVERED_STATUSES =
        EnumSet.of(NotificationDeliveryStatus.DELIVERED, NotificationDeliveryStatus.ACKED);
    private static final Pattern SECRET_PATTERN = Pattern.compile(
        "(?i)(bearer\\s+[A-Za-z0-9._\\-~+/=]+|(password|secret|token|api[_-]?key|signing[_-]?key)\\s*[:=]\\s*\\S+)"
    );

    private final OutboxEventRepository outboxEventRepository;
    private final NotificationRepository notificationRepository;
    private final NotificationDeliveryAttemptRepository attemptRepository;
    private final UserSessionRepository userSessionRepository;
    private final NotificationPreferenceService preferenceService;
    private final NotificationDeliveryTransport deliveryTransport;
    private final SystemMonitoringService systemMonitoringService;
    private final NotificationDispatchProperties dispatchProperties;
    private final TransactionTemplate writeTx;
    private final Clock utcClock;

    public NotificationOutboxDispatcher(
        OutboxEventRepository outboxEventRepository,
        NotificationRepository notificationRepository,
        NotificationDeliveryAttemptRepository attemptRepository,
        NotificationPreferenceService preferenceService,
        NotificationDeliveryTransport deliveryTransport,
        SystemMonitoringService systemMonitoringService,
        NotificationDispatchProperties dispatchProperties,
        PlatformTransactionManager transactionManager,
        Clock utcClock
    ) {
        this(
            outboxEventRepository,
            notificationRepository,
            attemptRepository,
            null,
            preferenceService,
            deliveryTransport,
            systemMonitoringService,
            dispatchProperties,
            transactionManager,
            utcClock
        );
    }

    @Autowired
    public NotificationOutboxDispatcher(
        OutboxEventRepository outboxEventRepository,
        NotificationRepository notificationRepository,
        NotificationDeliveryAttemptRepository attemptRepository,
        UserSessionRepository userSessionRepository,
        NotificationPreferenceService preferenceService,
        NotificationDeliveryTransport deliveryTransport,
        SystemMonitoringService systemMonitoringService,
        NotificationDispatchProperties dispatchProperties,
        PlatformTransactionManager transactionManager,
        Clock utcClock
    ) {
        this.outboxEventRepository = outboxEventRepository;
        this.notificationRepository = notificationRepository;
        this.attemptRepository = attemptRepository;
        this.userSessionRepository = userSessionRepository;
        this.preferenceService = preferenceService;
        this.deliveryTransport = deliveryTransport;
        this.systemMonitoringService = systemMonitoringService;
        this.dispatchProperties = dispatchProperties;
        this.writeTx = new TransactionTemplate(transactionManager);
        this.utcClock = utcClock;
    }

    public DispatchBatchSummary dispatchPendingBatch() {
        return dispatchPendingBatch(dispatchProperties.effectiveBatchSize());
    }

    public DispatchBatchSummary dispatchPendingBatch(int requestedBatchSize) {
        int effectiveBatchSize = Math.min(
            NotificationDispatchProperties.MAX_ALLOWED_BATCH_SIZE,
            Math.max(1, requestedBatchSize)
        );
        DispatchBatchSummary summary = writeTx.execute(status -> processBatchInTransaction(effectiveBatchSize));
        return summary != null ? summary : new DispatchBatchSummary(0, 0, 0, 0, 0, 0, 0);
    }

    private DispatchBatchSummary processBatchInTransaction(int effectiveBatchSize) {
        List<OutboxEventEntity> claimed = outboxEventRepository
            .claimPendingBatchByAggregateTypeForUpdateSkipLocked(
                NotificationService.AGGREGATE_NOTIFICATION_DISPATCH,
                effectiveBatchSize
            );
        if (claimed.isEmpty()) {
            return new DispatchBatchSummary(0, 0, 0, 0, 0, 0, 0);
        }

        Instant nowUtc = utcClock.instant().truncatedTo(ChronoUnit.MICROS);
        int delivered = 0;
        int droppedOffline = 0;
        int suppressed = 0;
        int deferredBackoff = 0;
        int retriedPending = 0;
        int failed = 0;

        for (OutboxEventEntity outbox : claimed) {
            if (!NotificationService.AGGREGATE_NOTIFICATION_DISPATCH.equals(outbox.getAggregateType())
                || outbox.getPublishStatus() != OutboxPublishStatus.PENDING) {
                continue;
            }
            ItemOutcome itemOutcome = dispatchSingleEvent(outbox, nowUtc);
            switch (itemOutcome) {
                case DELIVERED -> delivered++;
                case DROPPED_OFFLINE -> droppedOffline++;
                case SUPPRESSED -> suppressed++;
                case DEFERRED_BACKOFF -> deferredBackoff++;
                case RETRIED_PENDING -> retriedPending++;
                case FAILED -> failed++;
            }
        }

        return new DispatchBatchSummary(
            claimed.size(),
            delivered,
            droppedOffline,
            suppressed,
            deferredBackoff,
            retriedPending,
            failed
        );
    }

    private ItemOutcome dispatchSingleEvent(OutboxEventEntity outbox, Instant nowUtc) {
        Optional<NotificationEntity> notificationOpt = notificationRepository.findById(outbox.getAggregateId());
        if (notificationOpt.isEmpty()) {
            markPermanentlyFailedWithoutNotification(outbox, nowUtc);
            return ItemOutcome.FAILED;
        }
        NotificationEntity notification = notificationOpt.get();

        // Crash / replay idempotency: never re-deliver a notification already confirmed delivered/acked.
        if (attemptRepository.existsByNotification_IdAndDeliveryStatusIn(
            notification.getId(),
            TERMINAL_DELIVERED_STATUSES
        )) {
            outbox.setPublishStatus(OutboxPublishStatus.PUBLISHED);
            outbox.setPublishedAtUtc(nowUtc);
            outboxEventRepository.saveAndFlush(outbox);
            return ItemOutcome.DELIVERED;
        }

        int currentRetries = outbox.getRetryCount() == null ? 0 : Byte.toUnsignedInt(outbox.getRetryCount());
        int maxRetries = dispatchProperties.effectiveMaxRetries();

        if (currentRetries > 0) {
            Optional<NotificationDeliveryAttemptEntity> latestAttempt =
                attemptRepository.findTopByNotification_IdOrderByAttemptNumberDescIdDesc(notification.getId());
            if (latestAttempt.isPresent()) {
                long backoffMs = computeBackoffMs(currentRetries);
                Instant nextEligibleUtc = latestAttempt.get().getAttemptedAtUtc().plusMillis(backoffMs);
                if (nowUtc.isBefore(nextEligibleUtc)) {
                    return ItemOutcome.DEFERRED_BACKOFF;
                }
            }
        }

        if (currentRetries >= maxRetries || currentRetries >= MAX_ATTEMPT_BYTE) {
            transitionOutboxToFailed(
                outbox,
                notification,
                currentRetries,
                nowUtc,
                "Dispatch retry limit (" + maxRetries + ") exhausted."
            );
            return ItemOutcome.FAILED;
        }

        if (notification.getDeletedAtUtc() != null) {
            recordAttempt(
                notification,
                nextAttemptByte(currentRetries),
                NotificationDeliveryStatus.DROPPED_OFFLINE,
                "Notification was soft-deleted before dispatch.",
                nowUtc
            );
            markPublished(outbox, nowUtc);
            return ItemOutcome.SUPPRESSED;
        }

        NotificationDeliveryEligibility eligibility = preferenceService.evaluateDelivery(
            notification.getUser().getId(),
            notification.getEventSource(),
            notification.getCategory()
        );
        if (!eligibility.websocketToastAllowed()) {
            String reason = eligibility.muted()
                ? "Real-time delivery muted by user notification preference window."
                : "Real-time WebSocket delivery disabled or below configured minimum severity.";
            recordAttempt(
                notification,
                nextAttemptByte(currentRetries),
                NotificationDeliveryStatus.DROPPED_OFFLINE,
                reason,
                nowUtc
            );
            markPublished(outbox, nowUtc);
            return ItemOutcome.SUPPRESSED;
        }

        NotificationDeliveryResult result;
        try {
            result = deliveryTransport.deliver(NotificationService.toResponse(notification), eligibility);
        } catch (RuntimeException ex) {
            return handleFailureAttempt(
                outbox,
                notification,
                currentRetries,
                maxRetries,
                nowUtc,
                sanitizeFailureDetail(ex)
            );
        }

        if (result == null || result.outcome() == null) {
            return handleFailureAttempt(
                outbox,
                notification,
                currentRetries,
                maxRetries,
                nowUtc,
                "Notification delivery transport returned empty result."
            );
        }

        return switch (result.outcome()) {
            case DELIVERED -> {
                recordAttempt(
                    notification,
                    nextAttemptByte(currentRetries),
                    NotificationDeliveryStatus.DELIVERED,
                    sanitizeStringDetail(result.detail()),
                    nowUtc,
                    result.sessionJti()
                );
                markPublished(outbox, nowUtc);
                yield ItemOutcome.DELIVERED;
            }
            case TRANSPORT_ACCEPTED_AWAITING_ACK -> handleAcceptedAwaitingAck(
                outbox,
                notification,
                currentRetries,
                maxRetries,
                nowUtc,
                sanitizeStringDetail(result.detail()) != null
                    ? sanitizeStringDetail(result.detail())
                    : "Dispatched to WebSocket transport; awaiting client ACK.",
                result.sessionJti()
            );
            case TRANSPORT_UNAVAILABLE -> {
                String offlineDetail = sanitizeStringDetail(result.detail());
                if (offlineDetail == null) {
                    offlineDetail = UnavailableWebSocketNotificationTransport.OFFLINE_DETAIL;
                }
                recordAttempt(
                    notification,
                    nextAttemptByte(currentRetries),
                    NotificationDeliveryStatus.DROPPED_OFFLINE,
                    offlineDetail,
                    nowUtc,
                    result.sessionJti()
                );
                markPublished(outbox, nowUtc);
                yield ItemOutcome.DROPPED_OFFLINE;
            }
            case RETRYABLE_FAILURE -> handleFailureAttempt(
                outbox,
                notification,
                currentRetries,
                maxRetries,
                nowUtc,
                sanitizeStringDetail(result.detail()) != null
                    ? sanitizeStringDetail(result.detail())
                    : "Transient notification transport failure."
            );
        };
    }

    private ItemOutcome handleAcceptedAwaitingAck(
        OutboxEventEntity outbox,
        NotificationEntity notification,
        int currentRetries,
        int maxRetries,
        Instant nowUtc,
        String safeDetail,
        String sessionJti
    ) {
        if (currentRetries >= MAX_ATTEMPT_BYTE) {
            transitionOutboxToFailed(
                outbox,
                notification,
                currentRetries,
                nowUtc,
                "Transport accepted up to DB retry cap without client ACK."
            );
            return ItemOutcome.FAILED;
        }
        int nextRetries = currentRetries + 1;
        outbox.setRetryCount((byte) nextRetries);
        if (nextRetries >= maxRetries || nextRetries >= MAX_ATTEMPT_BYTE) {
            transitionOutboxToFailed(
                outbox,
                notification,
                nextRetries,
                nowUtc,
                "Transport accepted (" + maxRetries + " attempts) without client acknowledgment."
            );
            return ItemOutcome.FAILED;
        }
        recordAttempt(
            notification,
            (byte) nextRetries,
            NotificationDeliveryStatus.PENDING,
            safeDetail,
            nowUtc,
            sessionJti
        );
        outbox.setPublishStatus(OutboxPublishStatus.PENDING);
        outboxEventRepository.saveAndFlush(outbox);
        return ItemOutcome.RETRIED_PENDING;
    }

    private ItemOutcome handleFailureAttempt(
        OutboxEventEntity outbox,
        NotificationEntity notification,
        int currentRetries,
        int maxRetries,
        Instant nowUtc,
        String safeFailureDetail
    ) {
        if (currentRetries >= MAX_ATTEMPT_BYTE) {
            transitionOutboxToFailed(outbox, notification, currentRetries, nowUtc, safeFailureDetail);
            return ItemOutcome.FAILED;
        }

        int nextRetries = currentRetries + 1;
        outbox.setRetryCount((byte) nextRetries);

        if (nextRetries >= maxRetries || nextRetries >= MAX_ATTEMPT_BYTE) {
            transitionOutboxToFailed(outbox, notification, nextRetries, nowUtc, safeFailureDetail);
            return ItemOutcome.FAILED;
        }

        recordAttempt(
            notification,
            (byte) nextRetries,
            NotificationDeliveryStatus.PENDING,
            safeFailureDetail,
            nowUtc
        );
        outbox.setPublishStatus(OutboxPublishStatus.PENDING);
        outboxEventRepository.saveAndFlush(outbox);
        return ItemOutcome.RETRIED_PENDING;
    }

    private void transitionOutboxToFailed(
        OutboxEventEntity outbox,
        NotificationEntity notification,
        int attemptNumber,
        Instant nowUtc,
        String safeFailureDetail
    ) {
        byte boundedAttempt = (byte) Math.min(MAX_ATTEMPT_BYTE, Math.max(1, attemptNumber));
        recordAttempt(
            notification,
            boundedAttempt,
            NotificationDeliveryStatus.DROPPED_OFFLINE,
            safeFailureDetail,
            nowUtc
        );
        outbox.setPublishStatus(OutboxPublishStatus.FAILED);
        outboxEventRepository.saveAndFlush(outbox);

        Map<String, Object> failurePayload = new LinkedHashMap<>();
        failurePayload.put("outboxId", outbox.getId());
        failurePayload.put("aggregateType", outbox.getAggregateType());
        failurePayload.put("notificationUuid", notification.getExternalUuid().toString());
        failurePayload.put("retryCount", Byte.toUnsignedInt(outbox.getRetryCount()));
        failurePayload.put("errorDetail", safeFailureDetail);
        systemMonitoringService.recordSystemEvent(new RecordSystemEventCommand(
            "NOTIFICATION_DISPATCHER",
            "NOTIFICATION_DISPATCH_FAILED",
            SystemEventSeverity.ERROR,
            outbox.getCorrelationId(),
            failurePayload
        ));
    }

    private void markPermanentlyFailedWithoutNotification(OutboxEventEntity outbox, Instant nowUtc) {
        outbox.setPublishStatus(OutboxPublishStatus.FAILED);
        outboxEventRepository.saveAndFlush(outbox);
        systemMonitoringService.recordSystemEvent(new RecordSystemEventCommand(
            "NOTIFICATION_DISPATCHER",
            "NOTIFICATION_DISPATCH_ORPHANED",
            SystemEventSeverity.ERROR,
            outbox.getCorrelationId(),
            Map.of(
                "outboxId", outbox.getId(),
                "aggregateId", outbox.getAggregateId(),
                "errorDetail", "Target notification record missing at dispatch time."
            )
        ));
    }

    private void markPublished(OutboxEventEntity outbox, Instant nowUtc) {
        outbox.setPublishStatus(OutboxPublishStatus.PUBLISHED);
        outbox.setPublishedAtUtc(nowUtc);
        outboxEventRepository.saveAndFlush(outbox);
    }

    private void recordAttempt(
        NotificationEntity notification,
        byte attemptNumber,
        NotificationDeliveryStatus status,
        String errorDetail,
        Instant attemptedAtUtc
    ) {
        recordAttempt(notification, attemptNumber, status, errorDetail, attemptedAtUtc, null);
    }

    private void recordAttempt(
        NotificationEntity notification,
        byte attemptNumber,
        NotificationDeliveryStatus status,
        String errorDetail,
        Instant attemptedAtUtc,
        String sessionJti
    ) {
        NotificationDeliveryAttemptEntity attempt = new NotificationDeliveryAttemptEntity();
        attempt.setNotification(notification);
        if (userSessionRepository != null && sessionJti != null && !sessionJti.isBlank()) {
            UserSessionEntity userSession = userSessionRepository.findBySessionJti(sessionJti).orElse(null);
            attempt.setUserSession(userSession);
        }
        attempt.setDeliveryChannel(NotificationDeliveryChannel.WEBSOCKET);
        attempt.setDeliveryStatus(status);
        attempt.setAttemptNumber(attemptNumber);
        attempt.setErrorDetail(errorDetail);
        attempt.setAttemptedAtUtc(attemptedAtUtc);
        attemptRepository.saveAndFlush(attempt);
    }

    private long computeBackoffMs(int retryCount) {
        long initial = dispatchProperties.effectiveInitialBackoffMs();
        long max = dispatchProperties.effectiveMaxBackoffMs();
        if (initial <= 0L) {
            return 0L;
        }
        int exponent = Math.min(20, Math.max(0, retryCount - 1));
        long multiplier = 1L << exponent;
        if (initial > max / multiplier) {
            return max;
        }
        return Math.min(max, initial * multiplier);
    }

    private static byte nextAttemptByte(int currentRetries) {
        return (byte) Math.min(MAX_ATTEMPT_BYTE, Math.max(1, currentRetries + 1));
    }

    static String sanitizeFailureDetail(Throwable ex) {
        if (ex == null) {
            return "Notification delivery failure.";
        }
        String raw = ex.getMessage();
        String sanitized = sanitizeStringDetail(raw);
        String prefix = ex.getClass().getSimpleName();
        String combined = sanitized == null ? prefix : prefix + ": " + sanitized;
        return combined.length() <= MAX_ERROR_DETAIL_LENGTH
            ? combined
            : combined.substring(0, MAX_ERROR_DETAIL_LENGTH);
    }

    private static String sanitizeStringDetail(String detail) {
        if (detail == null || detail.isBlank()) {
            return null;
        }
        String singleLine = detail.replace('\r', ' ').replace('\n', ' ').trim();
        String redacted = SECRET_PATTERN.matcher(singleLine).replaceAll("[REDACTED]");
        return redacted.length() <= MAX_ERROR_DETAIL_LENGTH
            ? redacted
            : redacted.substring(0, MAX_ERROR_DETAIL_LENGTH);
    }

    private enum ItemOutcome {
        DELIVERED,
        DROPPED_OFFLINE,
        SUPPRESSED,
        DEFERRED_BACKOFF,
        RETRIED_PENDING,
        FAILED
    }

    public record DispatchBatchSummary(
        int claimedCount,
        int deliveredCount,
        int droppedOfflineCount,
        int suppressedCount,
        int deferredBackoffCount,
        int retriedPendingCount,
        int failedCount
    ) {
    }
}
