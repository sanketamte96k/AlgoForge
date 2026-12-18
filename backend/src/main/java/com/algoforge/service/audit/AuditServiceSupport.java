package com.algoforge.service.audit;

import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.entity.ServiceHealthEventEntity;
import com.algoforge.entity.StrategyDeploymentAuditEntity;
import com.algoforge.entity.SystemEventEntity;
import com.algoforge.service.audit.dto.AuditAndMonitoringDtos.ServiceHealthEventResponse;
import com.algoforge.service.audit.dto.AuditAndMonitoringDtos.StrategyDeploymentAuditResponse;
import com.algoforge.service.audit.dto.AuditAndMonitoringDtos.SystemEventResponse;
import java.time.Instant;
import java.util.Map;
import org.slf4j.MDC;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/** Shared validation, bounded pagination, and DTO mapping helpers for audit and monitoring services. */
final class AuditServiceSupport {

    static final int DEFAULT_PAGE_SIZE = 20;
    static final int MAX_PAGE_SIZE = 100;
    static final int MAX_CORRELATION_LENGTH = 64;

    private AuditServiceSupport() {
    }

    static Pageable normalizePageable(Pageable pageable) {
        if (pageable == null || pageable.isUnpaged()) {
            return PageRequest.of(0, DEFAULT_PAGE_SIZE);
        }
        int page = Math.max(0, pageable.getPageNumber());
        int size = Math.min(MAX_PAGE_SIZE, Math.max(1, pageable.getPageSize()));
        return PageRequest.of(page, size);
    }

    static void validateDateRange(Instant fromUtc, Instant toUtc) {
        if (fromUtc != null && toUtc != null && fromUtc.isAfter(toUtc)) {
            throw new BusinessRuleViolationException(
                "INVALID_DATE_RANGE",
                "Filter start timestamp fromUtc must not be after toUtc."
            );
        }
    }

    static String normalizeBlankToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    static String requireNonBlankText(String value, String errorCode, String message, int maxLength) {
        if (value == null || value.isBlank()) {
            throw new BusinessRuleViolationException(errorCode, message);
        }
        String trimmed = value.trim();
        return trimmed.length() <= maxLength ? trimmed : trimmed.substring(0, maxLength);
    }

    static String truncateNullable(String value, int maxLength) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.length() <= maxLength ? trimmed : trimmed.substring(0, maxLength);
    }

    static String resolveCorrelationId(String correlationId) {
        String candidate = correlationId;
        if (candidate == null || candidate.isBlank()) {
            candidate = MDC.get("correlationId");
        }
        if (candidate == null || candidate.isBlank()) {
            candidate = UuidV7Generator.generate().toString();
        }
        String trimmed = candidate.trim();
        return trimmed.length() <= MAX_CORRELATION_LENGTH
            ? trimmed
            : trimmed.substring(0, MAX_CORRELATION_LENGTH);
    }

    static String serializeJsonOrNull(ObjectMapper objectMapper, Map<String, ?> payload) {
        if (payload == null || payload.isEmpty()) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JacksonException ex) {
            throw new BusinessRuleViolationException(
                "INVALID_JSON_PAYLOAD",
                "Structured audit or monitoring payload could not be serialized to JSON."
            );
        }
    }

    static StrategyDeploymentAuditResponse toDeploymentAuditResponse(StrategyDeploymentAuditEntity entity) {
        return new StrategyDeploymentAuditResponse(
            entity.getExternalUuid(),
            entity.getStrategyVersion().getExternalUuid(),
            entity.getStrategyDeploymentRecord().getExternalUuid(),
            entity.getActorUser().getExternalUuid(),
            entity.getActorUser().getUsername(),
            entity.getAuditAction(),
            Boolean.TRUE.equals(entity.getTwoFactorVerified()),
            entity.getComment(),
            entity.getOccurredAtUtc()
        );
    }

    static SystemEventResponse toSystemEventResponse(SystemEventEntity entity) {
        return new SystemEventResponse(
            entity.getId(),
            entity.getServiceName(),
            entity.getEventCode(),
            entity.getSeverity(),
            entity.getCorrelationId(),
            entity.getPayloadJson(),
            entity.getOccurredAtUtc()
        );
    }

    static ServiceHealthEventResponse toServiceHealthResponse(ServiceHealthEventEntity entity) {
        return new ServiceHealthEventResponse(
            entity.getId(),
            entity.getComponentName(),
            entity.getHealthStatus(),
            entity.getLatencyMs(),
            entity.getErrorMessage(),
            entity.getCheckedAtUtc()
        );
    }
}
