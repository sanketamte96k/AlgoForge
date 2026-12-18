package com.algoforge.service.audit;

import com.algoforge.common.api.PagedData;
import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.exception.ResourceNotFoundException;
import com.algoforge.common.exception.UnauthorizedOperationException;
import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.entity.StrategyDeploymentAuditEntity;
import com.algoforge.entity.StrategyDeploymentRecordEntity;
import com.algoforge.entity.StrategyVersionEntity;
import com.algoforge.entity.UserEntity;
import com.algoforge.enums.AuditActorType;
import com.algoforge.enums.DeploymentAuditAction;
import com.algoforge.enums.SecurityEventOutcome;
import com.algoforge.enums.SecurityEventSeverity;
import com.algoforge.repository.StrategyDeploymentAuditRepository;
import com.algoforge.repository.StrategyDeploymentRecordRepository;
import com.algoforge.repository.StrategyVersionRepository;
import com.algoforge.repository.UserRepository;
import com.algoforge.service.audit.dto.AuditAndMonitoringDtos.RecordStrategyDeploymentAuditCommand;
import com.algoforge.service.audit.dto.AuditAndMonitoringDtos.StrategyDeploymentAuditResponse;
import com.algoforge.service.notification.NotificationService;
import com.algoforge.service.notification.dto.NotificationDtos.CreateNotificationCommand;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Append-only service for recording and retrieving {@code strategy_deployment_audit} events
 * tied to verified strategy versions and deployment records. Never enables live trading execution.
 */
@Service
public class StrategyDeploymentAuditService {

    private static final int MAX_COMMENT_LENGTH = 500;

    private final StrategyDeploymentAuditRepository deploymentAuditRepository;
    private final StrategyVersionRepository strategyVersionRepository;
    private final StrategyDeploymentRecordRepository deploymentRecordRepository;
    private final UserRepository userRepository;
    private final SecurityAuditService securityAuditService;
    private final NotificationService notificationService;
    private final Clock utcClock;

    public StrategyDeploymentAuditService(
        StrategyDeploymentAuditRepository deploymentAuditRepository,
        StrategyVersionRepository strategyVersionRepository,
        StrategyDeploymentRecordRepository deploymentRecordRepository,
        UserRepository userRepository,
        SecurityAuditService securityAuditService,
        NotificationService notificationService,
        Clock utcClock
    ) {
        this.deploymentAuditRepository = deploymentAuditRepository;
        this.strategyVersionRepository = strategyVersionRepository;
        this.deploymentRecordRepository = deploymentRecordRepository;
        this.userRepository = userRepository;
        this.securityAuditService = securityAuditService;
        this.notificationService = notificationService;
        this.utcClock = utcClock;
    }

    @Transactional
    @PreAuthorize("hasAnyAuthority('STRATEGY_DEPLOY_PAPER','STRATEGY_WRITE','LIVE_APPROVE')")
    public StrategyDeploymentAuditResponse recordDeploymentAudit(RecordStrategyDeploymentAuditCommand command) {
        if (command == null) {
            throw new BusinessRuleViolationException(
                "INVALID_DEPLOYMENT_AUDIT",
                "Deployment audit command is required."
            );
        }
        if (command.strategyVersionUuid() == null || command.deploymentRecordUuid() == null) {
            throw new BusinessRuleViolationException(
                "INVALID_DEPLOYMENT_AUDIT",
                "strategyVersionUuid and deploymentRecordUuid are required."
            );
        }
        if (command.actorUserId() == null) {
            throw new BusinessRuleViolationException("INVALID_USER_ID", "actorUserId is required.");
        }
        if (command.auditAction() == null) {
            throw new BusinessRuleViolationException("INVALID_AUDIT_ACTION", "auditAction is required.");
        }
        if (command.auditAction() == DeploymentAuditAction.MANUAL_APPROVED && !command.twoFactorVerified()) {
            throw new BusinessRuleViolationException(
                "TWO_FACTOR_REQUIRED",
                "Two-factor verification is required to record a MANUAL_APPROVED deployment audit."
            );
        }

        String safeComment = AuditServiceSupport.requireNonBlankText(
            command.comment(),
            "INVALID_AUDIT_COMMENT",
            "Deployment audit comment is required.",
            MAX_COMMENT_LENGTH
        );

        UserEntity actor = userRepository.findById(command.actorUserId())
            .orElseThrow(() -> new ResourceNotFoundException("USER_NOT_FOUND", "Actor user account was not found."));
        StrategyVersionEntity strategyVersion = strategyVersionRepository
            .findByExternalUuid(command.strategyVersionUuid())
            .orElseThrow(() -> new ResourceNotFoundException("STRATEGY_VERSION_NOT_FOUND", "Strategy version was not found."));
        StrategyDeploymentRecordEntity deploymentRecord = deploymentRecordRepository
            .findByExternalUuid(command.deploymentRecordUuid())
            .orElseThrow(() -> new ResourceNotFoundException("DEPLOYMENT_RECORD_NOT_FOUND", "Strategy deployment record was not found."));

        if (!deploymentRecord.getStrategyVersion().getId().equals(strategyVersion.getId())) {
            throw new BusinessRuleViolationException(
                "DEPLOYMENT_RECORD_VERSION_MISMATCH",
                "Strategy deployment record does not belong to the specified strategy version."
            );
        }

        Instant nowUtc = utcClock.instant().truncatedTo(ChronoUnit.MICROS);
        String safeCorrelationId = AuditServiceSupport.resolveCorrelationId(command.correlationId());

        StrategyDeploymentAuditEntity entity = new StrategyDeploymentAuditEntity();
        entity.setExternalUuid(UuidV7Generator.generate());
        entity.setStrategyVersion(strategyVersion);
        entity.setStrategyDeploymentRecord(deploymentRecord);
        entity.setActorUser(actor);
        entity.setAuditAction(command.auditAction());
        entity.setTwoFactorVerified(command.twoFactorVerified());
        entity.setComment(safeComment);
        entity.setOccurredAtUtc(nowUtc);

        StrategyDeploymentAuditEntity saved = deploymentAuditRepository.saveAndFlush(entity);

        SecurityEventSeverity severity = switch (command.auditAction()) {
            case MANUAL_APPROVED, HALTED, REJECTED -> SecurityEventSeverity.WARNING;
            default -> SecurityEventSeverity.INFO;
        };
        securityAuditService.recordSecurityAndAudit(
            actor,
            AuditActorType.USER,
            null,
            "STRATEGY_DEPLOYMENT_" + command.auditAction().name(),
            severity,
            command.auditAction() == DeploymentAuditAction.REJECTED
                ? SecurityEventOutcome.FAILURE
                : SecurityEventOutcome.SUCCESS,
            "StrategyDeploymentRecord",
            deploymentRecord.getExternalUuid().toString(),
            safeComment,
            null,
            Map.of(
                "deploymentAuditUuid", saved.getExternalUuid().toString(),
                "strategyVersionUuid", strategyVersion.getExternalUuid().toString(),
                "auditAction", command.auditAction().name(),
                "targetMode", deploymentRecord.getTargetMode().name(),
                "twoFactorVerified", command.twoFactorVerified()
            ),
            command.sourceIp(),
            safeCorrelationId
        );

        if (command.auditAction() == DeploymentAuditAction.REJECTED) {
            notificationService.createNotification(new CreateNotificationCommand(
                strategyVersion.getStrategy().getOwnerUser().getId(),
                "STRATEGY_DEPLOYMENT_FAILED",
                null,
                "STRATEGY",
                null,
                null,
                null,
                Map.of(
                    "deploymentAuditUuid", saved.getExternalUuid().toString(),
                    "deploymentRecordUuid", deploymentRecord.getExternalUuid().toString(),
                    "strategyVersionUuid", strategyVersion.getExternalUuid().toString(),
                    "targetMode", deploymentRecord.getTargetMode().name(),
                    "reason", safeComment
                ),
                "strategy-deploy-failed:" + saved.getExternalUuid(),
                safeCorrelationId,
                strategyVersion.getExternalUuid(),
                null,
                null,
                null,
                null
            ));
        }

        return AuditServiceSupport.toDeploymentAuditResponse(saved);
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAnyAuthority('AUDIT_READ','STRATEGY_READ')")
    public PagedData<StrategyDeploymentAuditResponse> listForStrategyVersion(
        UUID strategyVersionUuid,
        Long actorUserId,
        boolean canAuditRead,
        Pageable pageable
    ) {
        if (strategyVersionUuid == null) {
            throw new BusinessRuleViolationException("INVALID_STRATEGY_VERSION_UUID", "strategyVersionUuid is required.");
        }
        StrategyVersionEntity version = strategyVersionRepository.findByExternalUuid(strategyVersionUuid)
            .orElseThrow(() -> new ResourceNotFoundException("STRATEGY_VERSION_NOT_FOUND", "Strategy version was not found."));
        enforceStrategyReadAccess(version, actorUserId, canAuditRead);

        Page<StrategyDeploymentAuditEntity> page = deploymentAuditRepository
            .findByStrategyVersion_IdOrderByOccurredAtUtcDescIdDesc(
                version.getId(),
                AuditServiceSupport.normalizePageable(pageable)
            );
        return PagedData.fromPage(page, AuditServiceSupport::toDeploymentAuditResponse);
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAnyAuthority('AUDIT_READ','STRATEGY_READ')")
    public PagedData<StrategyDeploymentAuditResponse> listForDeploymentRecord(
        UUID deploymentRecordUuid,
        Long actorUserId,
        boolean canAuditRead,
        Pageable pageable
    ) {
        if (deploymentRecordUuid == null) {
            throw new BusinessRuleViolationException("INVALID_DEPLOYMENT_RECORD_UUID", "deploymentRecordUuid is required.");
        }
        StrategyDeploymentRecordEntity record = deploymentRecordRepository.findByExternalUuid(deploymentRecordUuid)
            .orElseThrow(() -> new ResourceNotFoundException("DEPLOYMENT_RECORD_NOT_FOUND", "Strategy deployment record was not found."));
        enforceStrategyReadAccess(record.getStrategyVersion(), actorUserId, canAuditRead);

        Page<StrategyDeploymentAuditEntity> page = deploymentAuditRepository
            .findFilteredDeploymentAudits(
                null,
                record.getId(),
                null,
                null,
                null,
                null,
                AuditServiceSupport.normalizePageable(pageable)
            );
        return PagedData.fromPage(page, AuditServiceSupport::toDeploymentAuditResponse);
    }

    private static void enforceStrategyReadAccess(
        StrategyVersionEntity version,
        Long actorUserId,
        boolean canAuditRead
    ) {
        if (canAuditRead) {
            return;
        }
        Long ownerId = version.getStrategy().getOwnerUser().getId();
        if (actorUserId == null || !ownerId.equals(actorUserId)) {
            throw new UnauthorizedOperationException(
                "STRATEGY_DEPLOYMENT_AUDIT_DENIED",
                "Viewing another user's strategy deployment audit requires AUDIT_READ authority."
            );
        }
    }
}
