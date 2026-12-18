package com.algoforge.web.audit;

import com.algoforge.common.api.ApiResponse;
import com.algoforge.common.api.PagedData;
import com.algoforge.common.mapping.MappingSupport;
import com.algoforge.common.validation.ValidUuid;
import com.algoforge.enums.AuditActorType;
import com.algoforge.enums.ConfigChangeDomain;
import com.algoforge.enums.DeploymentAuditAction;
import com.algoforge.enums.ExchangeChannelConnectionState;
import com.algoforge.enums.ExchangeChannelType;
import com.algoforge.enums.SecurityEventOutcome;
import com.algoforge.enums.SecurityEventSeverity;
import com.algoforge.service.audit.AuditQueryService;
import com.algoforge.service.audit.dto.AuditAndMonitoringDtos.AuditLogFilter;
import com.algoforge.service.audit.dto.AuditAndMonitoringDtos.AuditLogResponse;
import com.algoforge.service.audit.dto.AuditAndMonitoringDtos.ConfigurationChangeFilter;
import com.algoforge.service.audit.dto.AuditAndMonitoringDtos.ConfigurationChangeLogResponse;
import com.algoforge.service.audit.dto.AuditAndMonitoringDtos.ExchangeConnectionEventFilter;
import com.algoforge.service.audit.dto.AuditAndMonitoringDtos.ExchangeConnectionEventResponse;
import com.algoforge.service.audit.dto.AuditAndMonitoringDtos.SecurityEventFilter;
import com.algoforge.service.audit.dto.AuditAndMonitoringDtos.SecurityEventResponse;
import com.algoforge.service.audit.dto.AuditAndMonitoringDtos.StrategyDeploymentAuditFilter;
import com.algoforge.service.audit.dto.AuditAndMonitoringDtos.StrategyDeploymentAuditResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Strictly read-only REST API for append-only audit logs, security events, configuration change
 * logs, strategy deployment audit records, and exchange connection events. Exposes zero mutations.
 */
@Validated
@RestController
@RequestMapping("/api/v1/audit")
@PreAuthorize("hasAuthority('AUDIT_READ')")
public class AuditController {

    private static final int MAX_PAGE_SIZE = 100;

    private final AuditQueryService auditQueryService;

    public AuditController(AuditQueryService auditQueryService) {
        this.auditQueryService = auditQueryService;
    }

    @GetMapping("/logs")
    public ResponseEntity<ApiResponse<PagedData<AuditLogResponse>>> queryAuditLogs(
        @RequestParam(required = false) @Size(max = 64) String eventType,
        @RequestParam(required = false) AuditActorType actorType,
        @RequestParam(required = false) @ValidUuid String actorUserUuid,
        @RequestParam(required = false) @Size(max = 64) String entityType,
        @RequestParam(required = false) @Size(max = 64) String entityId,
        @RequestParam(required = false) @Size(max = 64) String correlationId,
        @RequestParam(required = false) Instant fromUtc,
        @RequestParam(required = false) Instant toUtc,
        @RequestParam(defaultValue = "0") @Min(0) int page,
        @RequestParam(defaultValue = "20") @Min(1) @Max(MAX_PAGE_SIZE) int size,
        HttpServletRequest httpRequest
    ) {
        PagedData<AuditLogResponse> result = auditQueryService.queryAuditLogs(
            new AuditLogFilter(
                eventType,
                actorType,
                parseOptionalUuid(actorUserUuid, "actorUserUuid"),
                entityType,
                entityId,
                correlationId,
                fromUtc,
                toUtc
            ),
            PageRequest.of(page, size)
        );
        return ResponseEntity.ok(ApiResponse.ok(result, httpRequest.getHeader("X-Correlation-Id")));
    }

    @GetMapping("/logs/{externalUuid}")
    public ResponseEntity<ApiResponse<AuditLogResponse>> getAuditLog(
        @PathVariable @ValidUuid String externalUuid,
        HttpServletRequest httpRequest
    ) {
        UUID uuid = MappingSupport.parseUuid(externalUuid, "externalUuid");
        return ResponseEntity.ok(ApiResponse.ok(
            auditQueryService.getAuditLog(uuid),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @GetMapping("/security-events")
    public ResponseEntity<ApiResponse<PagedData<SecurityEventResponse>>> querySecurityEvents(
        @RequestParam(required = false) @Size(max = 64) String securityEventType,
        @RequestParam(required = false) SecurityEventSeverity severity,
        @RequestParam(required = false) SecurityEventOutcome outcome,
        @RequestParam(required = false) @ValidUuid String userUuid,
        @RequestParam(required = false) Instant fromUtc,
        @RequestParam(required = false) Instant toUtc,
        @RequestParam(defaultValue = "0") @Min(0) int page,
        @RequestParam(defaultValue = "20") @Min(1) @Max(MAX_PAGE_SIZE) int size,
        HttpServletRequest httpRequest
    ) {
        PagedData<SecurityEventResponse> result = auditQueryService.querySecurityEvents(
            new SecurityEventFilter(
                securityEventType,
                severity,
                outcome,
                parseOptionalUuid(userUuid, "userUuid"),
                fromUtc,
                toUtc
            ),
            PageRequest.of(page, size)
        );
        return ResponseEntity.ok(ApiResponse.ok(result, httpRequest.getHeader("X-Correlation-Id")));
    }

    @GetMapping("/security-events/{externalUuid}")
    public ResponseEntity<ApiResponse<SecurityEventResponse>> getSecurityEvent(
        @PathVariable @ValidUuid String externalUuid,
        HttpServletRequest httpRequest
    ) {
        UUID uuid = MappingSupport.parseUuid(externalUuid, "externalUuid");
        return ResponseEntity.ok(ApiResponse.ok(
            auditQueryService.getSecurityEvent(uuid),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @GetMapping("/config-changes")
    public ResponseEntity<ApiResponse<PagedData<ConfigurationChangeLogResponse>>> queryConfigChanges(
        @RequestParam(required = false) ConfigChangeDomain configDomain,
        @RequestParam(required = false) @Size(max = 64) String targetTable,
        @RequestParam(required = false) @Positive Long targetRecordId,
        @RequestParam(required = false) @ValidUuid String changedByUserUuid,
        @RequestParam(required = false) Boolean twoFactorVerified,
        @RequestParam(required = false) Instant fromUtc,
        @RequestParam(required = false) Instant toUtc,
        @RequestParam(defaultValue = "0") @Min(0) int page,
        @RequestParam(defaultValue = "20") @Min(1) @Max(MAX_PAGE_SIZE) int size,
        HttpServletRequest httpRequest
    ) {
        PagedData<ConfigurationChangeLogResponse> result = auditQueryService.queryConfigurationChanges(
            new ConfigurationChangeFilter(
                configDomain,
                targetTable,
                targetRecordId,
                parseOptionalUuid(changedByUserUuid, "changedByUserUuid"),
                twoFactorVerified,
                fromUtc,
                toUtc
            ),
            PageRequest.of(page, size)
        );
        return ResponseEntity.ok(ApiResponse.ok(result, httpRequest.getHeader("X-Correlation-Id")));
    }

    @GetMapping("/config-changes/{externalUuid}")
    public ResponseEntity<ApiResponse<ConfigurationChangeLogResponse>> getConfigChange(
        @PathVariable @ValidUuid String externalUuid,
        HttpServletRequest httpRequest
    ) {
        UUID uuid = MappingSupport.parseUuid(externalUuid, "externalUuid");
        return ResponseEntity.ok(ApiResponse.ok(
            auditQueryService.getConfigurationChange(uuid),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @GetMapping("/deployment-audits")
    public ResponseEntity<ApiResponse<PagedData<StrategyDeploymentAuditResponse>>> queryDeploymentAudits(
        @RequestParam(required = false) @ValidUuid String strategyVersionUuid,
        @RequestParam(required = false) @ValidUuid String deploymentRecordUuid,
        @RequestParam(required = false) @ValidUuid String actorUserUuid,
        @RequestParam(required = false) DeploymentAuditAction auditAction,
        @RequestParam(required = false) Instant fromUtc,
        @RequestParam(required = false) Instant toUtc,
        @RequestParam(defaultValue = "0") @Min(0) int page,
        @RequestParam(defaultValue = "20") @Min(1) @Max(MAX_PAGE_SIZE) int size,
        HttpServletRequest httpRequest
    ) {
        PagedData<StrategyDeploymentAuditResponse> result = auditQueryService.queryStrategyDeploymentAudits(
            new StrategyDeploymentAuditFilter(
                parseOptionalUuid(strategyVersionUuid, "strategyVersionUuid"),
                parseOptionalUuid(deploymentRecordUuid, "deploymentRecordUuid"),
                parseOptionalUuid(actorUserUuid, "actorUserUuid"),
                auditAction,
                fromUtc,
                toUtc
            ),
            PageRequest.of(page, size)
        );
        return ResponseEntity.ok(ApiResponse.ok(result, httpRequest.getHeader("X-Correlation-Id")));
    }

    @GetMapping("/exchange-connection-events")
    public ResponseEntity<ApiResponse<PagedData<ExchangeConnectionEventResponse>>> queryExchangeConnectionEvents(
        @RequestParam(required = false) @Size(max = 32) String exchangeCode,
        @RequestParam(required = false) @ValidUuid String exchangeAccountUuid,
        @RequestParam(required = false) ExchangeChannelType channelType,
        @RequestParam(required = false) ExchangeChannelConnectionState connectionState,
        @RequestParam(required = false) Instant fromUtc,
        @RequestParam(required = false) Instant toUtc,
        @RequestParam(defaultValue = "0") @Min(0) int page,
        @RequestParam(defaultValue = "20") @Min(1) @Max(MAX_PAGE_SIZE) int size,
        HttpServletRequest httpRequest
    ) {
        PagedData<ExchangeConnectionEventResponse> result = auditQueryService.queryExchangeConnectionEvents(
            new ExchangeConnectionEventFilter(
                exchangeCode,
                parseOptionalUuid(exchangeAccountUuid, "exchangeAccountUuid"),
                channelType,
                connectionState,
                fromUtc,
                toUtc
            ),
            PageRequest.of(page, size)
        );
        return ResponseEntity.ok(ApiResponse.ok(result, httpRequest.getHeader("X-Correlation-Id")));
    }

    private static UUID parseOptionalUuid(String value, String fieldName) {
        return value == null ? null : MappingSupport.parseUuid(value, fieldName);
    }
}
