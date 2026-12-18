package com.algoforge.service.audit;

import com.algoforge.common.api.PagedData;
import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.exception.ResourceNotFoundException;
import com.algoforge.entity.AuditLogEntity;
import com.algoforge.entity.ConfigurationChangeLogEntity;
import com.algoforge.entity.ExchangeAccountEntity;
import com.algoforge.entity.ExchangeConnectionEventEntity;
import com.algoforge.entity.ExchangeEntity;
import com.algoforge.entity.SecurityEventEntity;
import com.algoforge.entity.StrategyDeploymentAuditEntity;
import com.algoforge.entity.StrategyDeploymentRecordEntity;
import com.algoforge.entity.StrategyVersionEntity;
import com.algoforge.entity.UserEntity;
import com.algoforge.repository.AuditLogRepository;
import com.algoforge.repository.ConfigurationChangeLogRepository;
import com.algoforge.repository.ExchangeAccountRepository;
import com.algoforge.repository.ExchangeConnectionEventRepository;
import com.algoforge.repository.ExchangeRepository;
import com.algoforge.repository.SecurityEventRepository;
import com.algoforge.repository.StrategyDeploymentAuditRepository;
import com.algoforge.repository.StrategyDeploymentRecordRepository;
import com.algoforge.repository.StrategyVersionRepository;
import com.algoforge.repository.UserRepository;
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
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Strictly read-only, bounded, deterministic query service for append-only audit logs,
 * security events, configuration change logs, strategy deployment audits, and exchange
 * connection events. Never exposes update or delete mutations.
 */
@Service
@Transactional(readOnly = true)
@PreAuthorize("hasAuthority('AUDIT_READ')")
public class AuditQueryService {

    private final AuditLogRepository auditLogRepository;
    private final SecurityEventRepository securityEventRepository;
    private final ConfigurationChangeLogRepository configurationChangeLogRepository;
    private final StrategyDeploymentAuditRepository strategyDeploymentAuditRepository;
    private final ExchangeConnectionEventRepository exchangeConnectionEventRepository;
    private final UserRepository userRepository;
    private final StrategyVersionRepository strategyVersionRepository;
    private final StrategyDeploymentRecordRepository deploymentRecordRepository;
    private final ExchangeRepository exchangeRepository;
    private final ExchangeAccountRepository exchangeAccountRepository;

    public AuditQueryService(
        AuditLogRepository auditLogRepository,
        SecurityEventRepository securityEventRepository,
        ConfigurationChangeLogRepository configurationChangeLogRepository,
        StrategyDeploymentAuditRepository strategyDeploymentAuditRepository,
        ExchangeConnectionEventRepository exchangeConnectionEventRepository,
        UserRepository userRepository,
        StrategyVersionRepository strategyVersionRepository,
        StrategyDeploymentRecordRepository deploymentRecordRepository,
        ExchangeRepository exchangeRepository,
        ExchangeAccountRepository exchangeAccountRepository
    ) {
        this.auditLogRepository = auditLogRepository;
        this.securityEventRepository = securityEventRepository;
        this.configurationChangeLogRepository = configurationChangeLogRepository;
        this.strategyDeploymentAuditRepository = strategyDeploymentAuditRepository;
        this.exchangeConnectionEventRepository = exchangeConnectionEventRepository;
        this.userRepository = userRepository;
        this.strategyVersionRepository = strategyVersionRepository;
        this.deploymentRecordRepository = deploymentRecordRepository;
        this.exchangeRepository = exchangeRepository;
        this.exchangeAccountRepository = exchangeAccountRepository;
    }

    public PagedData<AuditLogResponse> queryAuditLogs(AuditLogFilter filter, Pageable pageable) {
        Pageable bounded = AuditServiceSupport.normalizePageable(pageable);
        AuditLogFilter safe = filter != null
            ? filter
            : new AuditLogFilter(null, null, null, null, null, null, null, null);
        AuditServiceSupport.validateDateRange(safe.fromUtc(), safe.toUtc());

        Long actorUserId = null;
        if (safe.actorUserUuid() != null) {
            Optional<UserEntity> userOpt = userRepository.findByExternalUuid(safe.actorUserUuid());
            if (userOpt.isEmpty()) {
                return PagedData.fromPage(Page.empty(bounded), AuditQueryService::toAuditLogResponse);
            }
            actorUserId = userOpt.get().getId();
        }

        Page<AuditLogEntity> page = auditLogRepository.findFilteredAuditLogs(
            AuditServiceSupport.normalizeBlankToNull(safe.eventType()),
            safe.actorType(),
            actorUserId,
            AuditServiceSupport.normalizeBlankToNull(safe.entityType()),
            AuditServiceSupport.normalizeBlankToNull(safe.entityId()),
            AuditServiceSupport.normalizeBlankToNull(safe.correlationId()),
            safe.fromUtc(),
            safe.toUtc(),
            bounded
        );
        return PagedData.fromPage(page, AuditQueryService::toAuditLogResponse);
    }

    public AuditLogResponse getAuditLog(UUID externalUuid) {
        if (externalUuid == null) {
            throw new BusinessRuleViolationException("INVALID_AUDIT_UUID", "Audit log externalUuid is required.");
        }
        AuditLogEntity entity = auditLogRepository.findByExternalUuid(externalUuid)
            .orElseThrow(() -> new ResourceNotFoundException("AUDIT_LOG_NOT_FOUND", "Audit log record was not found."));
        return toAuditLogResponse(entity);
    }

    public PagedData<SecurityEventResponse> querySecurityEvents(SecurityEventFilter filter, Pageable pageable) {
        Pageable bounded = AuditServiceSupport.normalizePageable(pageable);
        SecurityEventFilter safe = filter != null
            ? filter
            : new SecurityEventFilter(null, null, null, null, null, null);
        AuditServiceSupport.validateDateRange(safe.fromUtc(), safe.toUtc());

        Long userId = null;
        if (safe.userUuid() != null) {
            Optional<UserEntity> userOpt = userRepository.findByExternalUuid(safe.userUuid());
            if (userOpt.isEmpty()) {
                return PagedData.fromPage(Page.empty(bounded), AuditQueryService::toSecurityEventResponse);
            }
            userId = userOpt.get().getId();
        }

        Page<SecurityEventEntity> page = securityEventRepository.findFilteredSecurityEvents(
            AuditServiceSupport.normalizeBlankToNull(safe.securityEventType()),
            safe.severity(),
            safe.outcome(),
            userId,
            safe.fromUtc(),
            safe.toUtc(),
            bounded
        );
        return PagedData.fromPage(page, AuditQueryService::toSecurityEventResponse);
    }

    public SecurityEventResponse getSecurityEvent(UUID externalUuid) {
        if (externalUuid == null) {
            throw new BusinessRuleViolationException("INVALID_SECURITY_EVENT_UUID", "Security event externalUuid is required.");
        }
        SecurityEventEntity entity = securityEventRepository.findByExternalUuid(externalUuid)
            .orElseThrow(() -> new ResourceNotFoundException("SECURITY_EVENT_NOT_FOUND", "Security event was not found."));
        return toSecurityEventResponse(entity);
    }

    public PagedData<ConfigurationChangeLogResponse> queryConfigurationChanges(
        ConfigurationChangeFilter filter,
        Pageable pageable
    ) {
        Pageable bounded = AuditServiceSupport.normalizePageable(pageable);
        ConfigurationChangeFilter safe = filter != null
            ? filter
            : new ConfigurationChangeFilter(null, null, null, null, null, null, null);
        AuditServiceSupport.validateDateRange(safe.fromUtc(), safe.toUtc());

        Long changedByUserId = null;
        if (safe.changedByUserUuid() != null) {
            Optional<UserEntity> userOpt = userRepository.findByExternalUuid(safe.changedByUserUuid());
            if (userOpt.isEmpty()) {
                return PagedData.fromPage(Page.empty(bounded), AuditQueryService::toConfigChangeResponse);
            }
            changedByUserId = userOpt.get().getId();
        }

        Page<ConfigurationChangeLogEntity> page = configurationChangeLogRepository.findFilteredConfigurationChanges(
            safe.configDomain(),
            AuditServiceSupport.normalizeBlankToNull(safe.targetTable()),
            safe.targetRecordId(),
            changedByUserId,
            safe.twoFactorVerified(),
            safe.fromUtc(),
            safe.toUtc(),
            bounded
        );
        return PagedData.fromPage(page, AuditQueryService::toConfigChangeResponse);
    }

    public ConfigurationChangeLogResponse getConfigurationChange(UUID externalUuid) {
        if (externalUuid == null) {
            throw new BusinessRuleViolationException("INVALID_CONFIG_CHANGE_UUID", "Configuration change externalUuid is required.");
        }
        ConfigurationChangeLogEntity entity = configurationChangeLogRepository.findByExternalUuid(externalUuid)
            .orElseThrow(() -> new ResourceNotFoundException("CONFIG_CHANGE_NOT_FOUND", "Configuration change record was not found."));
        return toConfigChangeResponse(entity);
    }

    public PagedData<StrategyDeploymentAuditResponse> queryStrategyDeploymentAudits(
        StrategyDeploymentAuditFilter filter,
        Pageable pageable
    ) {
        Pageable bounded = AuditServiceSupport.normalizePageable(pageable);
        StrategyDeploymentAuditFilter safe = filter != null
            ? filter
            : new StrategyDeploymentAuditFilter(null, null, null, null, null, null);
        AuditServiceSupport.validateDateRange(safe.fromUtc(), safe.toUtc());

        Long strategyVersionId = null;
        if (safe.strategyVersionUuid() != null) {
            Optional<StrategyVersionEntity> verOpt = strategyVersionRepository.findByExternalUuid(safe.strategyVersionUuid());
            if (verOpt.isEmpty()) {
                return PagedData.fromPage(Page.empty(bounded), AuditServiceSupport::toDeploymentAuditResponse);
            }
            strategyVersionId = verOpt.get().getId();
        }

        Long deploymentRecordId = null;
        if (safe.deploymentRecordUuid() != null) {
            Optional<StrategyDeploymentRecordEntity> recOpt = deploymentRecordRepository.findByExternalUuid(safe.deploymentRecordUuid());
            if (recOpt.isEmpty()) {
                return PagedData.fromPage(Page.empty(bounded), AuditServiceSupport::toDeploymentAuditResponse);
            }
            deploymentRecordId = recOpt.get().getId();
        }

        Long actorUserId = null;
        if (safe.actorUserUuid() != null) {
            Optional<UserEntity> actorOpt = userRepository.findByExternalUuid(safe.actorUserUuid());
            if (actorOpt.isEmpty()) {
                return PagedData.fromPage(Page.empty(bounded), AuditServiceSupport::toDeploymentAuditResponse);
            }
            actorUserId = actorOpt.get().getId();
        }

        Page<StrategyDeploymentAuditEntity> page = strategyDeploymentAuditRepository.findFilteredDeploymentAudits(
            strategyVersionId,
            deploymentRecordId,
            actorUserId,
            safe.auditAction(),
            safe.fromUtc(),
            safe.toUtc(),
            bounded
        );
        return PagedData.fromPage(page, AuditServiceSupport::toDeploymentAuditResponse);
    }

    public PagedData<ExchangeConnectionEventResponse> queryExchangeConnectionEvents(
        ExchangeConnectionEventFilter filter,
        Pageable pageable
    ) {
        Pageable bounded = AuditServiceSupport.normalizePageable(pageable);
        ExchangeConnectionEventFilter safe = filter != null
            ? filter
            : new ExchangeConnectionEventFilter(null, null, null, null, null, null);
        AuditServiceSupport.validateDateRange(safe.fromUtc(), safe.toUtc());

        Long exchangeId = null;
        String code = AuditServiceSupport.normalizeBlankToNull(safe.exchangeCode());
        if (code != null) {
            Optional<ExchangeEntity> exOpt = exchangeRepository.findByExchangeCode(code.toUpperCase(Locale.ROOT));
            if (exOpt.isEmpty()) {
                return PagedData.fromPage(Page.empty(bounded), AuditQueryService::toExchangeEventResponse);
            }
            exchangeId = exOpt.get().getId();
        }

        Long exchangeAccountId = null;
        if (safe.exchangeAccountUuid() != null) {
            Optional<ExchangeAccountEntity> acctOpt = exchangeAccountRepository.findByExternalUuid(safe.exchangeAccountUuid());
            if (acctOpt.isEmpty()) {
                return PagedData.fromPage(Page.empty(bounded), AuditQueryService::toExchangeEventResponse);
            }
            exchangeAccountId = acctOpt.get().getId();
        }

        Page<ExchangeConnectionEventEntity> page = exchangeConnectionEventRepository.findFilteredConnectionEvents(
            exchangeId,
            exchangeAccountId,
            safe.channelType(),
            safe.connectionState(),
            safe.fromUtc(),
            safe.toUtc(),
            bounded
        );
        return PagedData.fromPage(page, AuditQueryService::toExchangeEventResponse);
    }

    private static AuditLogResponse toAuditLogResponse(AuditLogEntity entity) {
        return new AuditLogResponse(
            entity.getExternalUuid(),
            entity.getActorUser() != null ? entity.getActorUser().getExternalUuid() : null,
            entity.getActorUser() != null ? entity.getActorUser().getUsername() : null,
            entity.getActorType(),
            entity.getEventType(),
            entity.getEntityType(),
            entity.getEntityId(),
            entity.getActionSummary(),
            entity.getBeforeStateJson(),
            entity.getAfterStateJson(),
            entity.getCorrelationId(),
            entity.getIpAddress(),
            entity.getOccurredAtUtc()
        );
    }

    private static SecurityEventResponse toSecurityEventResponse(SecurityEventEntity entity) {
        return new SecurityEventResponse(
            entity.getExternalUuid(),
            entity.getUser() != null ? entity.getUser().getExternalUuid() : null,
            entity.getUser() != null ? entity.getUser().getUsername() : null,
            entity.getUserSession() != null ? entity.getUserSession().getExternalUuid() : null,
            entity.getSecurityEventType(),
            entity.getSeverity(),
            entity.getOutcome(),
            entity.getSourceIp(),
            entity.getDetail(),
            entity.getOccurredAtUtc()
        );
    }

    private static ConfigurationChangeLogResponse toConfigChangeResponse(ConfigurationChangeLogEntity entity) {
        return new ConfigurationChangeLogResponse(
            entity.getExternalUuid(),
            entity.getChangedByUser().getExternalUuid(),
            entity.getChangedByUser().getUsername(),
            entity.getConfigDomain(),
            entity.getTargetTable(),
            entity.getTargetRecordId(),
            entity.getPreviousJson(),
            entity.getNewJson(),
            entity.getChangeReason(),
            Boolean.TRUE.equals(entity.getTwoFactorVerified()),
            entity.getChangedAtUtc()
        );
    }

    private static ExchangeConnectionEventResponse toExchangeEventResponse(ExchangeConnectionEventEntity entity) {
        return new ExchangeConnectionEventResponse(
            entity.getId(),
            entity.getExchange().getExternalUuid(),
            entity.getExchange().getExchangeCode(),
            entity.getExchangeAccount() != null ? entity.getExchangeAccount().getExternalUuid() : null,
            entity.getChannelType(),
            entity.getConnectionState(),
            entity.getReasonDetail(),
            entity.getOccurredAtUtc()
        );
    }
}
