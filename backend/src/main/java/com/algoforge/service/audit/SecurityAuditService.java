package com.algoforge.service.audit;

import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.entity.AuditLogEntity;
import com.algoforge.entity.SecurityEventEntity;
import com.algoforge.entity.UserEntity;
import com.algoforge.entity.UserSessionEntity;
import com.algoforge.enums.AuditActorType;
import com.algoforge.enums.NotificationCategory;
import com.algoforge.enums.SecurityEventOutcome;
import com.algoforge.enums.SecurityEventSeverity;
import com.algoforge.repository.AuditLogRepository;
import com.algoforge.repository.SecurityEventRepository;
import com.algoforge.service.notification.NotificationService;
import com.algoforge.service.notification.dto.NotificationDtos.CreateNotificationCommand;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/**
 * Append-only security and audit event recording service writing sanitized records to
 * {@code security_events} and {@code audit_logs}, and persisting {@code AUTH_SECURITY_ALERT}
 * notifications for non-risk {@link SecurityEventSeverity#CRITICAL} events with a target user.
 * Never stores raw passwords, hashes, or bearer tokens.
 */
@Service
public class SecurityAuditService {

    private static final int MAX_DETAIL_LENGTH = 500;
    private static final int MAX_SUMMARY_LENGTH = 255;
    private static final int MAX_IP_LENGTH = 45;
    private static final int MAX_CORRELATION_LENGTH = 64;
    private static final Set<String> DOMAIN_PRODUCER_ENTITY_TYPES = Set.of(
        "EMERGENCY_STOP",
        "PORTFOLIO_RISK",
        "RISK_EVENT"
    );

    private final SecurityEventRepository securityEventRepository;
    private final AuditLogRepository auditLogRepository;
    private final NotificationService notificationService;
    private final ObjectMapper objectMapper;
    private final Clock utcClock;

    public SecurityAuditService(
        SecurityEventRepository securityEventRepository,
        AuditLogRepository auditLogRepository,
        NotificationService notificationService,
        ObjectMapper objectMapper,
        Clock utcClock
    ) {
        this.securityEventRepository = securityEventRepository;
        this.auditLogRepository = auditLogRepository;
        this.notificationService = notificationService;
        this.objectMapper = objectMapper;
        this.utcClock = utcClock;
    }

    @Transactional
    public void recordSecurityAndAudit(
        UserEntity actorOrTargetUser,
        AuditActorType actorType,
        UserSessionEntity session,
        String eventType,
        SecurityEventSeverity severity,
        SecurityEventOutcome outcome,
        String entityType,
        String entityId,
        String summary,
        Map<String, ?> beforeState,
        Map<String, ?> afterState,
        String sourceIp,
        String correlationId
    ) {
        Instant now = utcClock.instant();
        String safeIp = normalizeIp(sourceIp);
        String safeCorrelationId = normalizeCorrelationId(correlationId);

        SecurityEventEntity securityEvent = new SecurityEventEntity();
        securityEvent.setExternalUuid(UuidV7Generator.generate());
        securityEvent.setUser(actorOrTargetUser);
        securityEvent.setUserSession(session);
        securityEvent.setSecurityEventType(truncate(eventType, 64));
        securityEvent.setSeverity(severity);
        securityEvent.setOutcome(outcome);
        securityEvent.setSourceIp(safeIp);
        securityEvent.setDetail(truncate(summary, MAX_DETAIL_LENGTH));
        securityEvent.setOccurredAtUtc(now);
        SecurityEventEntity savedSecurityEvent = securityEventRepository.saveAndFlush(securityEvent);

        AuditLogEntity auditLog = new AuditLogEntity();
        auditLog.setExternalUuid(UuidV7Generator.generate());
        auditLog.setActorUser(actorOrTargetUser);
        auditLog.setActorType(actorType);
        auditLog.setEventType(truncate(eventType, 64));
        auditLog.setEntityType(truncate(entityType, 64));
        auditLog.setEntityId(truncate(entityId, 64));
        auditLog.setActionSummary(truncate(summary, MAX_SUMMARY_LENGTH));
        auditLog.setBeforeStateJson(toJsonOrNull(beforeState));
        auditLog.setAfterStateJson(toJsonOrNull(afterState));
        auditLog.setCorrelationId(safeCorrelationId);
        auditLog.setIpAddress(safeIp);
        auditLog.setOccurredAtUtc(now);
        auditLogRepository.saveAndFlush(auditLog);

        if (severity == SecurityEventSeverity.CRITICAL
            && actorOrTargetUser != null
            && (entityType == null || !DOMAIN_PRODUCER_ENTITY_TYPES.contains(entityType))) {
            notificationService.createNotification(new CreateNotificationCommand(
                actorOrTargetUser.getId(),
                "AUTH_SECURITY_ALERT",
                NotificationCategory.CRITICAL,
                "SECURITY",
                null,
                null,
                null,
                Map.of(
                    "securityEventUuid", savedSecurityEvent.getExternalUuid().toString(),
                    "eventType", truncate(eventType, 64),
                    "outcome", outcome.name(),
                    "entityType", truncate(entityType, 64),
                    "entityId", truncate(entityId, 64)
                ),
                "sec-alert:" + savedSecurityEvent.getExternalUuid(),
                safeCorrelationId,
                null,
                null,
                null,
                null,
                null
            ));
        }
    }

    private String toJsonOrNull(Map<String, ?> state) {
        if (state == null || state.isEmpty()) {
            return null;
        }
        return objectMapper.writeValueAsString(state);
    }

    private static String normalizeIp(String sourceIp) {
        if (sourceIp == null || sourceIp.isBlank()) {
            return "0.0.0.0";
        }
        String trimmed = sourceIp.trim();
        return trimmed.length() <= MAX_IP_LENGTH ? trimmed : trimmed.substring(0, MAX_IP_LENGTH);
    }

    private static String normalizeCorrelationId(String correlationId) {
        String candidate = correlationId;
        if (candidate == null || candidate.isBlank()) {
            candidate = MDC.get("correlationId");
        }
        if (candidate == null || candidate.isBlank()) {
            candidate = UUID.randomUUID().toString();
        }
        String trimmed = candidate.trim();
        return trimmed.length() <= MAX_CORRELATION_LENGTH
            ? trimmed
            : trimmed.substring(0, MAX_CORRELATION_LENGTH);
    }

    private static String truncate(String value, int maxLength) {
        if (value == null || value.isBlank()) {
            return "N/A";
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }
}
