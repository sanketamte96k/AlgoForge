package com.algoforge.service.audit.dto;

import com.algoforge.enums.AuditActorType;
import com.algoforge.enums.ConfigChangeDomain;
import com.algoforge.enums.DeploymentAuditAction;
import com.algoforge.enums.ExchangeChannelConnectionState;
import com.algoforge.enums.ExchangeChannelType;
import com.algoforge.enums.SecurityEventOutcome;
import com.algoforge.enums.SecurityEventSeverity;
import com.algoforge.enums.ServiceHealthStatus;
import com.algoforge.enums.SystemEventSeverity;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Immutable query filters, commands, and DTOs for Audit &amp; System Monitoring services. */
public final class AuditAndMonitoringDtos {

    private AuditAndMonitoringDtos() {
    }

    public record AuditLogFilter(
        String eventType,
        AuditActorType actorType,
        UUID actorUserUuid,
        String entityType,
        String entityId,
        String correlationId,
        Instant fromUtc,
        Instant toUtc
    ) {
    }

    public record SecurityEventFilter(
        String securityEventType,
        SecurityEventSeverity severity,
        SecurityEventOutcome outcome,
        UUID userUuid,
        Instant fromUtc,
        Instant toUtc
    ) {
    }

    public record ConfigurationChangeFilter(
        ConfigChangeDomain configDomain,
        String targetTable,
        Long targetRecordId,
        UUID changedByUserUuid,
        Boolean twoFactorVerified,
        Instant fromUtc,
        Instant toUtc
    ) {
    }

    public record StrategyDeploymentAuditFilter(
        UUID strategyVersionUuid,
        UUID deploymentRecordUuid,
        UUID actorUserUuid,
        DeploymentAuditAction auditAction,
        Instant fromUtc,
        Instant toUtc
    ) {
    }

    public record ExchangeConnectionEventFilter(
        String exchangeCode,
        UUID exchangeAccountUuid,
        ExchangeChannelType channelType,
        ExchangeChannelConnectionState connectionState,
        Instant fromUtc,
        Instant toUtc
    ) {
    }

    public record SystemEventFilter(
        String serviceName,
        String eventCode,
        SystemEventSeverity severity,
        String correlationId,
        Instant fromUtc,
        Instant toUtc
    ) {
    }

    public record ServiceHealthFilter(
        String componentName,
        ServiceHealthStatus healthStatus,
        Instant fromUtc,
        Instant toUtc
    ) {
    }

    public record AuditLogResponse(
        UUID externalUuid,
        UUID actorUserExternalUuid,
        String actorUsername,
        AuditActorType actorType,
        String eventType,
        String entityType,
        String entityId,
        String actionSummary,
        String beforeStateJson,
        String afterStateJson,
        String correlationId,
        String ipAddress,
        Instant occurredAtUtc
    ) {
    }

    public record SecurityEventResponse(
        UUID externalUuid,
        UUID userExternalUuid,
        String username,
        UUID sessionExternalUuid,
        String securityEventType,
        SecurityEventSeverity severity,
        SecurityEventOutcome outcome,
        String sourceIp,
        String detail,
        Instant occurredAtUtc
    ) {
    }

    public record ConfigurationChangeLogResponse(
        UUID externalUuid,
        UUID changedByUserExternalUuid,
        String changedByUsername,
        ConfigChangeDomain configDomain,
        String targetTable,
        Long targetRecordId,
        String previousJson,
        String newJson,
        String changeReason,
        boolean twoFactorVerified,
        Instant changedAtUtc
    ) {
    }

    public record RecordStrategyDeploymentAuditCommand(
        UUID strategyVersionUuid,
        UUID deploymentRecordUuid,
        Long actorUserId,
        DeploymentAuditAction auditAction,
        boolean twoFactorVerified,
        String comment,
        String correlationId,
        String sourceIp
    ) {
    }

    public record StrategyDeploymentAuditResponse(
        UUID externalUuid,
        UUID strategyVersionUuid,
        UUID deploymentRecordUuid,
        UUID actorUserExternalUuid,
        String actorUsername,
        DeploymentAuditAction auditAction,
        boolean twoFactorVerified,
        String comment,
        Instant occurredAtUtc
    ) {
    }

    public record ExchangeConnectionEventResponse(
        Long id,
        UUID exchangeExternalUuid,
        String exchangeCode,
        UUID exchangeAccountExternalUuid,
        ExchangeChannelType channelType,
        ExchangeChannelConnectionState connectionState,
        String reasonDetail,
        Instant occurredAtUtc
    ) {
    }

    public record RecordSystemEventCommand(
        String serviceName,
        String eventCode,
        SystemEventSeverity severity,
        String correlationId,
        Map<String, ?> payload
    ) {
    }

    public record SystemEventResponse(
        Long id,
        String serviceName,
        String eventCode,
        SystemEventSeverity severity,
        String correlationId,
        String payloadJson,
        Instant occurredAtUtc
    ) {
    }

    public record RecordServiceHealthCommand(
        String componentName,
        ServiceHealthStatus healthStatus,
        Integer latencyMs,
        String errorMessage
    ) {
    }

    public record ServiceHealthEventResponse(
        Long id,
        String componentName,
        ServiceHealthStatus healthStatus,
        Integer latencyMs,
        String errorMessage,
        Instant checkedAtUtc
    ) {
    }

    public record PlatformHealthSummaryResponse(
        Instant checkedAtUtc,
        boolean deltaExchangeEnabled,
        List<ServiceHealthEventResponse> components
    ) {
    }
}
