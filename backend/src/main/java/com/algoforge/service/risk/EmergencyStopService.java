package com.algoforge.service.risk;

import com.algoforge.common.api.PagedData;
import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.exception.ResourceNotFoundException;
import com.algoforge.common.exception.UnauthorizedOperationException;
import com.algoforge.common.mapping.MappingSupport;
import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.entity.EmergencyStopEventEntity;
import com.algoforge.entity.PaperEmergencyCloseExecutionEntity;
import com.algoforge.entity.PaperReconciliationRunEntity;
import com.algoforge.entity.PortfolioEntity;
import com.algoforge.entity.UserEntity;
import com.algoforge.enums.AccountScope;
import com.algoforge.enums.AuditActorType;
import com.algoforge.enums.EmergencyStopScope;
import com.algoforge.enums.OrderStatus;
import com.algoforge.enums.OutboxPublishStatus;
import com.algoforge.enums.PaperEmergencyCloseStatus;
import com.algoforge.enums.PaperReconciliationStatus;
import com.algoforge.enums.PositionStatus;
import com.algoforge.enums.SecurityEventOutcome;
import com.algoforge.enums.SecurityEventSeverity;
import com.algoforge.repository.EmergencyStopEventRepository;
import com.algoforge.repository.OutboxEventRepository;
import com.algoforge.repository.PaperEmergencyCloseExecutionRepository;
import com.algoforge.repository.PaperOrderRepository;
import com.algoforge.repository.PaperPositionRepository;
import com.algoforge.repository.PaperReconciliationRunRepository;
import com.algoforge.repository.PaperTradingSessionRepository;
import com.algoforge.repository.PaperTransactionRepository;
import com.algoforge.repository.PortfolioRepository;
import com.algoforge.repository.PortfolioTransactionRepository;
import com.algoforge.repository.UserRepository;
import com.algoforge.service.audit.SecurityAuditService;
import com.algoforge.service.execution.paper.PaperEvidenceCollectionService;
import com.algoforge.service.identity.AuthenticatedUserPrincipal;
import com.algoforge.service.identity.RbacConstants;
import com.algoforge.service.notification.NotificationService;
import com.algoforge.service.notification.dto.NotificationDtos.CreateNotificationCommand;
import com.algoforge.service.risk.EmergencyExecutionControlPort.EmergencyControlDispatchResult;
import com.algoforge.service.risk.dto.RiskDtos.EmergencyStopResponse;
import com.algoforge.service.risk.dto.RiskDtos.ResetEmergencyStopRequest;
import com.algoforge.service.risk.dto.RiskDtos.TriggerEmergencyStopRequest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.hibernate.Hibernate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Manual trigger, inspection, and strict {@code KILL_SWITCH_RESET}-gated clearing of emergency
 * risk locks. Persistent emergency locks never auto-clear and cannot be bypassed by operators or
 * client-supplied booleans; server-side persisted reconciliation and emergency-close completion
 * evidence are strictly required before clearance.
 */
@Service
public class EmergencyStopService {

    private static final Set<OrderStatus> OPEN_ORDER_STATUSES = Set.of(
        OrderStatus.CREATED,
        OrderStatus.SUBMITTED,
        OrderStatus.ACKNOWLEDGED,
        OrderStatus.PARTIALLY_FILLED
    );

    private final EmergencyStopEventRepository emergencyStopRepository;
    private final PortfolioRepository portfolioRepository;
    private final UserRepository userRepository;
    private final EmergencyExecutionControlPort emergencyControlPort;
    private final SecurityAuditService securityAuditService;
    private final NotificationService notificationService;
    private final PaperReconciliationRunRepository paperReconciliationRunRepository;
    private final PaperEmergencyCloseExecutionRepository paperEmergencyCloseExecutionRepository;
    private final PaperOrderRepository paperOrderRepository;
    private final PaperPositionRepository paperPositionRepository;
    private final PaperTradingSessionRepository paperTradingSessionRepository;
    private final PortfolioTransactionRepository portfolioTransactionRepository;
    private final PaperTransactionRepository paperTransactionRepository;
    private final OutboxEventRepository outboxEventRepository;
    private final PaperEvidenceCollectionService paperEvidenceCollectionService;
    private final TransactionTemplate resetTxTemplate;
    private final TransactionTemplate readTargetTxTemplate;
    private final TransactionTemplate requiresNewTxTemplate;
    private final Clock utcClock;
    private final long maxReconciliationAgeSeconds;

    public EmergencyStopService(
        EmergencyStopEventRepository emergencyStopRepository,
        PortfolioRepository portfolioRepository,
        UserRepository userRepository,
        EmergencyExecutionControlPort emergencyControlPort,
        SecurityAuditService securityAuditService,
        NotificationService notificationService,
        PaperReconciliationRunRepository paperReconciliationRunRepository,
        PaperEmergencyCloseExecutionRepository paperEmergencyCloseExecutionRepository,
        PaperOrderRepository paperOrderRepository,
        PaperPositionRepository paperPositionRepository,
        PaperTradingSessionRepository paperTradingSessionRepository,
        PortfolioTransactionRepository portfolioTransactionRepository,
        PaperTransactionRepository paperTransactionRepository,
        OutboxEventRepository outboxEventRepository,
        PaperEvidenceCollectionService paperEvidenceCollectionService,
        PlatformTransactionManager transactionManager,
        Clock utcClock,
        @Value("${algoforge.risk.emergency-reset-max-reconciliation-age-seconds:86400}")
        long maxReconciliationAgeSeconds
    ) {
        this.emergencyStopRepository = emergencyStopRepository;
        this.portfolioRepository = portfolioRepository;
        this.userRepository = userRepository;
        this.emergencyControlPort = emergencyControlPort;
        this.securityAuditService = securityAuditService;
        this.notificationService = notificationService;
        this.paperReconciliationRunRepository = paperReconciliationRunRepository;
        this.paperEmergencyCloseExecutionRepository = paperEmergencyCloseExecutionRepository;
        this.paperOrderRepository = paperOrderRepository;
        this.paperPositionRepository = paperPositionRepository;
        this.paperTradingSessionRepository = paperTradingSessionRepository;
        this.portfolioTransactionRepository = portfolioTransactionRepository;
        this.paperTransactionRepository = paperTransactionRepository;
        this.outboxEventRepository = outboxEventRepository;
        this.paperEvidenceCollectionService = paperEvidenceCollectionService;
        this.resetTxTemplate = new TransactionTemplate(transactionManager);
        this.resetTxTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRED);
        this.readTargetTxTemplate = new TransactionTemplate(transactionManager);
        this.readTargetTxTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.readTargetTxTemplate.setReadOnly(true);
        this.requiresNewTxTemplate = new TransactionTemplate(transactionManager);
        this.requiresNewTxTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.utcClock = utcClock;
        this.maxReconciliationAgeSeconds = maxReconciliationAgeSeconds > 0 ? maxReconciliationAgeSeconds : 86400L;
    }

    @Transactional
    @PreAuthorize("hasAuthority('KILL_SWITCH_TRIGGER')")
    public EmergencyStopResponse triggerEmergencyStop(
        TriggerEmergencyStopRequest request,
        Long actorUserId,
        String sourceIp,
        String correlationId
    ) {
        Instant nowUtc = utcClock.instant();
        String corrId = RiskCalculationSupport.resolveCorrelationId(correlationId);
        UserEntity actor = userRepository.findById(actorUserId)
            .orElseThrow(() -> new UnauthorizedOperationException("Actor user account not found."));

        PortfolioEntity portfolio = null;
        if (request.portfolioUuid() != null && !request.portfolioUuid().isBlank()) {
            UUID pUuid = MappingSupport.parseUuid(request.portfolioUuid(), "portfolioUuid");
            portfolio = portfolioRepository.findByExternalUuidForUpdate(pUuid)
                .orElseThrow(() -> new ResourceNotFoundException("Portfolio was not found."));
        } else if (request.scope() == EmergencyStopScope.PORTFOLIO) {
            throw new BusinessRuleViolationException(
                "PORTFOLIO_REQUIRED_FOR_PORTFOLIO_SCOPE",
                "portfolioUuid is required when EmergencyStopScope is PORTFOLIO."
            );
        }

        EmergencyStopEventEntity stop = new EmergencyStopEventEntity();
        stop.setExternalUuid(UuidV7Generator.generate());
        stop.setTriggeredByUser(actor);
        stop.setPortfolio(portfolio);
        stop.setTriggerSource(request.triggerSource());
        stop.setScope(request.scope());
        stop.setIsActive(Boolean.TRUE);
        stop.setCancelledOrdersCount(0);
        stop.setReason(RiskCalculationSupport.truncate(request.reason().trim(), 500));
        stop.setTriggeredAtUtc(nowUtc);
        EmergencyStopEventEntity saved = emergencyStopRepository.saveAndFlush(stop);

        if (portfolio != null) {
            EmergencyControlDispatchResult cancelRes = emergencyControlPort.requestPendingEntriesCancellation(
                portfolio, saved, corrId, nowUtc
            );
            emergencyControlPort.requestEmergencyPositionClose(portfolio, saved, corrId, nowUtc);
            saved.setCancelledOrdersCount(cancelRes.affectedPendingOrdersCount());
            saved = emergencyStopRepository.saveAndFlush(saved);
        }

        securityAuditService.recordSecurityAndAudit(
            actor, AuditActorType.USER, null,
            "EMERGENCY_STOP_TRIGGERED", SecurityEventSeverity.CRITICAL, SecurityEventOutcome.BLOCKED,
            "EMERGENCY_STOP", saved.getExternalUuid().toString(),
            "Manual emergency stop triggered (" + saved.getScope() + "): " + saved.getReason(),
            null,
            Map.of(
                "scope", saved.getScope().name(),
                "triggerSource", saved.getTriggerSource().name(),
                "portfolioUuid", portfolio == null ? "GLOBAL" : portfolio.getExternalUuid().toString()
            ),
            sourceIp, corrId
        );

        Long recipientUserId = portfolio != null ? portfolio.getUser().getId() : actor.getId();
        notificationService.createNotification(new CreateNotificationCommand(
            recipientUserId,
            "RISK_KILL_SWITCH",
            null,
            "RISK",
            null,
            null,
            null,
            Map.of(
                "emergencyStopUuid", saved.getExternalUuid().toString(),
                "scope", saved.getScope().name(),
                "triggerSource", saved.getTriggerSource().name(),
                "portfolioUuid", portfolio == null ? "GLOBAL" : portfolio.getExternalUuid().toString(),
                "cancelledOrdersCount", saved.getCancelledOrdersCount()
            ),
            "risk-kill-switch:" + saved.getExternalUuid(),
            corrId,
            null,
            null,
            null,
            null,
            saved.getRiskEvent() != null ? saved.getRiskEvent().getExternalUuid() : null
        ));
        return toResponse(saved);
    }

    @PreAuthorize("hasAuthority('KILL_SWITCH_RESET')")
    public EmergencyStopResponse resetEmergencyStop(
        UUID stopUuid,
        ResetEmergencyStopRequest request,
        Long actorUserId,
        String sourceIp,
        String correlationId
    ) {
        return resetEmergencyStop(
            stopUuid, request, actorUserId, hasEffectiveAuthority(RbacConstants.PERM_AUDIT_READ), sourceIp, correlationId
        );
    }

    @PreAuthorize("hasAuthority('KILL_SWITCH_RESET')")
    public EmergencyStopResponse resetEmergencyStop(
        UUID stopUuid,
        ResetEmergencyStopRequest request,
        Long actorUserId,
        boolean canAuditRead,
        String sourceIp,
        String correlationId
    ) {
        Instant nowUtc = utcClock.instant().truncatedTo(ChronoUnit.MICROS);
        String corrId = RiskCalculationSupport.resolveCorrelationId(correlationId);

        // 1. Validate caller security context in-memory BEFORE any database queries.
        enforceResetCallerAuthority(actorUserId);

        // 2. Resolve immutable routing target (portfolioId, scope) in a separate read-only tx so the
        //    authoritative reset transaction opens ZERO consistent snapshots ahead of FOR UPDATE locks
        //    and acquires locks in canonical Portfolio(s) -> Stop order (matching all writer paths).
        StopLockTarget lockTarget = readTargetTxTemplate.execute(st -> {
            EmergencyStopEventEntity meta = emergencyStopRepository.findByExternalUuid(stopUuid)
                .orElseThrow(() -> new ResourceNotFoundException("Emergency stop event was not found."));
            return new StopLockTarget(
                meta.getPortfolio() == null ? null : meta.getPortfolio().getId(),
                meta.getScope()
            );
        });
        if (lockTarget == null) {
            throw new ResourceNotFoundException("Emergency stop event was not found.");
        }

        return resetTxTemplate.execute(st -> executeResetEmergencyStop(
            stopUuid, lockTarget, request, actorUserId, canAuditRead, sourceIp, corrId, nowUtc
        ));
    }

    private EmergencyStopResponse executeResetEmergencyStop(
        UUID stopUuid,
        StopLockTarget lockTarget,
        ResetEmergencyStopRequest request,
        Long actorUserId,
        boolean canAuditRead,
        String sourceIp,
        String corrId,
        Instant nowUtc
    ) {
        // 3. Acquire authoritative PESSIMISTIC_WRITE (FOR UPDATE) locks as the VERY FIRST queries of
        //    the reset transaction, strictly ordered: affected portfolio(s) (id ASC) -> emergency stop.
        PortfolioEntity portfolio = null;
        List<PortfolioEntity> lockedScopePortfolios = List.of();
        if (lockTarget.portfolioId() != null) {
            portfolio = portfolioRepository.findByIdForUpdate(lockTarget.portfolioId())
                .orElseThrow(() -> new ResourceNotFoundException("Portfolio associated with emergency stop was not found."));
        } else if (lockTarget.scope() == EmergencyStopScope.GLOBAL) {
            lockedScopePortfolios = portfolioRepository.findAllOrderByIdAscForUpdate();
        } else if (lockTarget.scope() == EmergencyStopScope.PAPER_ONLY) {
            lockedScopePortfolios = portfolioRepository.findByAccountScopeOrderByIdAscForUpdate(AccountScope.PAPER);
        } else if (lockTarget.scope() == EmergencyStopScope.LIVE_ONLY) {
            lockedScopePortfolios = portfolioRepository.findByAccountScopeOrderByIdAscForUpdate(AccountScope.LIVE);
        }

        EmergencyStopEventEntity stop = emergencyStopRepository.findByExternalUuidForUpdate(stopUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Emergency stop event was not found."));

        Long actualPortfolioId = stop.getPortfolio() == null ? null : stop.getPortfolio().getId();
        if (!java.util.Objects.equals(actualPortfolioId, lockTarget.portfolioId())
            || stop.getScope() != lockTarget.scope()) {
            throw new BusinessRuleViolationException(
                "EMERGENCY_STOP_TARGET_CHANGED",
                "Emergency stop target scope changed unexpectedly during reset locking."
            );
        }

        // 4. Load actor ONLY after row locks are held so any subsequent consistent reads reflect
        //    state strictly committed prior to or synchronized under our FOR UPDATE locks.
        UserEntity actor = userRepository.findById(actorUserId)
            .orElseThrow(() -> new UnauthorizedOperationException("Actor user account not found."));

        boolean effectiveAuditRead = resolveEffectiveAuditRead(canAuditRead);
        if (portfolio != null) {
            if (!effectiveAuditRead && !portfolio.getUser().getId().equals(actorUserId)) {
                throw new UnauthorizedOperationException(
                    "EMERGENCY_STOP_RESET_FORBIDDEN",
                    "Clearing another user's portfolio emergency stop requires AUDIT_READ and KILL_SWITCH_RESET."
                );
            }
        } else if (!effectiveAuditRead) {
            throw new UnauthorizedOperationException(
                "AUDIT_READ_REQUIRED",
                "Clearing a platform-wide emergency stop requires AUDIT_READ and KILL_SWITCH_RESET."
            );
        }

        if (!Boolean.TRUE.equals(request.clearanceConfirmed())) {
            recordRejectedResetAudit(
                actor, stop, "EMERGENCY_CLEARANCE_CONFIRMATION_REQUIRED",
                "Clearing an emergency lock requires clearanceConfirmed=true.", sourceIp, corrId
            );
            throw new BusinessRuleViolationException(
                "EMERGENCY_CLEARANCE_CONFIRMATION_REQUIRED",
                "Clearing an emergency lock requires clearanceConfirmed=true."
            );
        }

        // Idempotent under concurrent or duplicate reset calls after verified clearance.
        if (!Boolean.TRUE.equals(stop.getIsActive())) {
            securityAuditService.recordSecurityAndAudit(
                actor, AuditActorType.USER, null,
                "EMERGENCY_STOP_RESET_IDEMPOTENT_REPLAY", SecurityEventSeverity.INFO, SecurityEventOutcome.SUCCESS,
                "EMERGENCY_STOP", stop.getExternalUuid().toString(),
                "Idempotent duplicate emergency-stop reset replay; lock was already cleared.",
                Map.of("isActive", false),
                Map.of("isActive", false, "idempotentReplay", true),
                sourceIp, corrId
            );
            return toResponse(stop);
        }

        ResetVerificationEvidence evidence = verifyServerSideResetEvidence(
            stop, portfolio, lockedScopePortfolios, nowUtc, actor, sourceIp, corrId
        );

        stop.setIsActive(Boolean.FALSE);
        stop.setResetByUser(actor);
        stop.setResetAtUtc(nowUtc);
        EmergencyStopEventEntity saved = emergencyStopRepository.saveAndFlush(stop);

        Map<String, Object> afterState = new LinkedHashMap<>();
        afterState.put("isActive", false);
        afterState.put("clearanceNote", request.clearanceNote().trim());
        afterState.put("serverVerifiedReconciliation", true);
        afterState.put("verifiedPaperPortfoliosCount", evidence.verifiedPaperPortfoliosCount());
        if (evidence.reconciliationRunUuid() != null) {
            afterState.put("reconciliationRunUuid", evidence.reconciliationRunUuid());
            afterState.put("reconciledAtUtc", evidence.reconciledAtUtc().toString());
        }
        if (!evidence.verifiedReconciliationUuids().isEmpty()) {
            afterState.put("verifiedReconciliationUuids", evidence.verifiedReconciliationUuids());
        }
        if (evidence.closeExecutionUuid() != null) {
            afterState.put("closeExecutionUuid", evidence.closeExecutionUuid());
        }

        securityAuditService.recordSecurityAndAudit(
            actor, AuditActorType.USER, null,
            "EMERGENCY_STOP_MANUALLY_CLEARED", SecurityEventSeverity.WARNING, SecurityEventOutcome.SUCCESS,
            "EMERGENCY_STOP", saved.getExternalUuid().toString(),
            "Authorized server-verified clearance of emergency lock: " + request.clearanceNote().trim(),
            Map.of("isActive", true),
            afterState,
            sourceIp, corrId
        );

        if (portfolio != null && portfolio.getAccountScope() == AccountScope.PAPER) {
            paperEvidenceCollectionService.recordEvidence(
                portfolio, null, null,
                "EMERGENCY_STOP_RESET",
                saved.getExternalUuid().toString(),
                corrId,
                afterState,
                null
            );
        }
        return toResponse(saved);
    }

    private ResetVerificationEvidence verifyServerSideResetEvidence(
        EmergencyStopEventEntity stop,
        PortfolioEntity portfolio,
        List<PortfolioEntity> lockedScopePortfolios,
        Instant nowUtc,
        UserEntity actor,
        String sourceIp,
        String corrId
    ) {
        if (portfolio != null) {
            if (portfolio.getAccountScope() == AccountScope.PAPER) {
                return verifyPaperPortfolioResetEvidence(stop, portfolio, nowUtc, actor, sourceIp, corrId);
            }
            // LIVE portfolio: ensure no unexpected pending RISK_RESERVATION locks remain
            if (!outboxEventRepository.findByAggregateTypeAndAggregateIdAndPublishStatusOrderByIdAscForUpdate(
                "RISK_RESERVATION", portfolio.getId(), OutboxPublishStatus.PENDING).isEmpty()) {
                rejectReset(actor, stop, "EMERGENCY_RESERVATION_UNRESOLVED",
                    "Pending RISK_RESERVATION locks remain on portfolio " + portfolio.getExternalUuid() + ".",
                    sourceIp, corrId);
            }
            return new ResetVerificationEvidence(null, null, null, 0, List.of());
        }

        List<String> reconUuids = new ArrayList<>();
        int verifiedCount = 0;
        for (PortfolioEntity p : lockedScopePortfolios) {
            if (p.getAccountScope() == AccountScope.PAPER) {
                if (hasPaperPortfolioExposureOrActivity(p.getId())) {
                    ResetVerificationEvidence ev = verifyPaperPortfolioResetEvidence(
                        stop, p, nowUtc, actor, sourceIp, corrId
                    );
                    verifiedCount++;
                    if (ev.reconciliationRunUuid() != null) {
                        reconUuids.add(ev.reconciliationRunUuid());
                    }
                }
            } else if (p.getAccountScope() == AccountScope.LIVE
                && (stop.getScope() == EmergencyStopScope.GLOBAL || stop.getScope() == EmergencyStopScope.LIVE_ONLY)) {
                if (!outboxEventRepository.findByAggregateTypeAndAggregateIdAndPublishStatusOrderByIdAscForUpdate(
                    "RISK_RESERVATION", p.getId(), OutboxPublishStatus.PENDING).isEmpty()) {
                    rejectReset(actor, stop, "EMERGENCY_RESERVATION_UNRESOLVED",
                        "Pending RISK_RESERVATION locks remain on LIVE portfolio " + p.getExternalUuid() + ".",
                        sourceIp, corrId);
                }
            }
        }
        return new ResetVerificationEvidence(
            reconUuids.size() == 1 ? reconUuids.get(0) : null,
            null,
            null,
            verifiedCount,
            List.copyOf(reconUuids)
        );
    }

    private boolean hasPaperPortfolioExposureOrActivity(Long portfolioId) {
        return paperOrderRepository.countByPaperTradingSession_Portfolio_IdAndStatusIn(portfolioId, OPEN_ORDER_STATUSES) > 0
            || paperPositionRepository.countByPortfolio_IdAndStatusIn(portfolioId, List.of(PositionStatus.OPEN)) > 0
            || !outboxEventRepository.findByAggregateTypeAndAggregateIdAndPublishStatusOrderByIdAscForUpdate(
                "RISK_RESERVATION", portfolioId, OutboxPublishStatus.PENDING).isEmpty()
            || portfolioTransactionRepository.existsByPortfolio_Id(portfolioId)
            || !paperEmergencyCloseExecutionRepository.findByPortfolioOrderByLatestForUpdate(
                portfolioId, PageRequest.of(0, 1)).isEmpty()
            || paperTradingSessionRepository.existsByPortfolio_Id(portfolioId)
            || paperTransactionRepository.existsByPortfolio_Id(portfolioId)
            || !paperReconciliationRunRepository.findByPortfolioIdOrderByLatestForUpdate(
                portfolioId, PageRequest.of(0, 1)).isEmpty();
    }

    private ResetVerificationEvidence verifyPaperPortfolioResetEvidence(
        EmergencyStopEventEntity stop,
        PortfolioEntity portfolio,
        Instant nowUtc,
        UserEntity actor,
        String sourceIp,
        String corrId
    ) {
        Long portfolioId = portfolio.getId();

        // 1. Live exposure & active risk reservations must be completely resolved (current reads under portfolio lock)
        long openOrders = paperOrderRepository.countByPaperTradingSession_Portfolio_IdAndStatusIn(
            portfolioId, OPEN_ORDER_STATUSES
        );
        long openPositions = paperPositionRepository.countByPortfolio_IdAndStatusIn(
            portfolioId, List.of(PositionStatus.OPEN)
        );
        boolean pendingRiskReservations = !outboxEventRepository
            .findByAggregateTypeAndAggregateIdAndPublishStatusOrderByIdAscForUpdate(
                "RISK_RESERVATION", portfolioId, OutboxPublishStatus.PENDING
            ).isEmpty();
        if (openOrders > 0 || openPositions > 0 || pendingRiskReservations) {
            rejectReset(
                actor, stop, "EMERGENCY_EXPOSURE_UNRESOLVED",
                "Cannot clear emergency stop while paper portfolio " + portfolio.getExternalUuid()
                    + " still has openOrders=" + openOrders + ", openPositions=" + openPositions
                    + ", pendingRiskReservations=" + pendingRiskReservations + ".",
                sourceIp, corrId
            );
        }

        // 2. Any in-progress emergency close blocks reset unconditionally (FOR UPDATE current read)
        if (!paperEmergencyCloseExecutionRepository.findByPortfolioAndStatusInForUpdate(
            portfolioId, List.of(PaperEmergencyCloseStatus.IN_PROGRESS), PageRequest.of(0, 1)).isEmpty()) {
            rejectReset(
                actor, stop, "EMERGENCY_CLOSE_PENDING",
                "Cannot clear emergency stop while an IN_PROGRESS paper emergency close exists on portfolio "
                    + portfolio.getExternalUuid() + ".",
                sourceIp, corrId
            );
        }

        // 3. Validate emergency close records scoped to this stop and portfolio (FOR UPDATE current read)
        List<PaperEmergencyCloseExecutionEntity> stopExecs = paperEmergencyCloseExecutionRepository
            .findByPortfolioAndStopOrderByLatestForUpdate(
                portfolioId, stop.getId(), PageRequest.of(0, 50)
            );
        Instant latestCloseCompletedAt = null;
        String verifiedCloseUuid = null;
        if (!stopExecs.isEmpty()) {
            PaperEmergencyCloseExecutionEntity latestForStop = stopExecs.get(0);
            validateCompletedCloseExecution(latestForStop, stop, portfolio, actor, sourceIp, corrId);
            latestCloseCompletedAt = latestForStop.getCompletedAtUtc();
            verifiedCloseUuid = latestForStop.getExternalUuid().toString();
        }

        List<PaperEmergencyCloseExecutionEntity> latestPortExecs = paperEmergencyCloseExecutionRepository
            .findByPortfolioOrderByLatestForUpdate(portfolioId, PageRequest.of(0, 1));
        if (!latestPortExecs.isEmpty()) {
            PaperEmergencyCloseExecutionEntity latestPortExec = latestPortExecs.get(0);
            if (!latestPortExec.getStartedAtUtc().isBefore(stop.getTriggeredAtUtc())) {
                validateCompletedCloseExecution(latestPortExec, stop, portfolio, actor, sourceIp, corrId);
                if (latestCloseCompletedAt == null || latestPortExec.getCompletedAtUtc().isAfter(latestCloseCompletedAt)) {
                    latestCloseCompletedAt = latestPortExec.getCompletedAtUtc();
                    verifiedCloseUuid = latestPortExec.getExternalUuid().toString();
                }
            }
        }

        // 4. Verify authoritative persisted BALANCED reconciliation for this portfolio (FOR UPDATE current read)
        List<PaperReconciliationRunEntity> reconList = paperReconciliationRunRepository
            .findByPortfolioIdOrderByLatestForUpdate(portfolioId, PageRequest.of(0, 1));
        PaperReconciliationRunEntity latestRecon = reconList.isEmpty() ? null : reconList.get(0);
        if (latestRecon == null || !latestRecon.getPortfolio().getId().equals(portfolioId)) {
            rejectReset(
                actor, stop, "EMERGENCY_RECONCILIATION_REQUIRED",
                "No persisted reconciliation run exists for paper portfolio " + portfolio.getExternalUuid() + ".",
                sourceIp, corrId
            );
        }
        if (latestRecon.getStatus() != PaperReconciliationStatus.BALANCED
            || (latestRecon.getDiscrepancyCount() != null && latestRecon.getDiscrepancyCount() > 0)
            || (latestRecon.getAmbiguousOrdersCount() != null && latestRecon.getAmbiguousOrdersCount() > 0)) {
            rejectReset(
                actor, stop, "EMERGENCY_RECONCILIATION_NOT_BALANCED",
                "Latest reconciliation " + latestRecon.getExternalUuid() + " has status=" + latestRecon.getStatus()
                    + " (discrepancies=" + latestRecon.getDiscrepancyCount()
                    + ", ambiguousOrders=" + latestRecon.getAmbiguousOrdersCount() + ").",
                sourceIp, corrId
            );
        }

        Instant reconAt = latestRecon.getReconciledAtUtc();
        if (reconAt.isBefore(stop.getTriggeredAtUtc())) {
            rejectReset(
                actor, stop, "EMERGENCY_RECONCILIATION_STALE",
                "Latest BALANCED reconciliation (" + reconAt + ") predates emergency stop trigger ("
                    + stop.getTriggeredAtUtc() + "). Run fresh reconciliation first.",
                sourceIp, corrId
            );
        }
        if (latestCloseCompletedAt != null && reconAt.isBefore(latestCloseCompletedAt)) {
            rejectReset(
                actor, stop, "EMERGENCY_RECONCILIATION_STALE",
                "Latest BALANCED reconciliation (" + reconAt + ") predates emergency close completion ("
                    + latestCloseCompletedAt + "). Run fresh post-close reconciliation first.",
                sourceIp, corrId
            );
        }
        if (Duration.between(reconAt, nowUtc).getSeconds() > maxReconciliationAgeSeconds) {
            rejectReset(
                actor, stop, "EMERGENCY_RECONCILIATION_STALE",
                "Latest BALANCED reconciliation (" + reconAt + ") exceeds maximum age of "
                    + maxReconciliationAgeSeconds + "s. Run fresh reconciliation first.",
                sourceIp, corrId
            );
        }

        // 5. Reject if newer ledger, paper tx, order, position, or close activity occurred after reconciliation
        boolean newerActivity = portfolioTransactionRepository.existsByPortfolio_IdAndOccurredAtUtcAfter(portfolioId, reconAt)
            || paperTransactionRepository.existsByPortfolio_IdAndOccurredAtUtcAfter(portfolioId, reconAt)
            || paperOrderRepository.existsByPaperTradingSession_Portfolio_IdAndUpdatedAtUtcAfter(portfolioId, reconAt)
            || paperPositionRepository.existsByPortfolio_IdAndUpdatedAtUtcAfter(portfolioId, reconAt)
            || paperEmergencyCloseExecutionRepository.existsByPortfolio_IdAndUpdatedAtUtcAfter(portfolioId, reconAt);
        if (newerActivity) {
            rejectReset(
                actor, stop, "EMERGENCY_RECONCILIATION_SUPERSEDED",
                "Portfolio " + portfolio.getExternalUuid() + " had trading, ledger, or close activity after "
                    + "reconciliation " + reconAt + ". Re-reconcile before clearing emergency stop.",
                sourceIp, corrId
            );
        }

        return new ResetVerificationEvidence(
            latestRecon.getExternalUuid().toString(),
            latestRecon.getReconciledAtUtc(),
            verifiedCloseUuid,
            1,
            List.of(latestRecon.getExternalUuid().toString())
        );
    }

    private void validateCompletedCloseExecution(
        PaperEmergencyCloseExecutionEntity exec,
        EmergencyStopEventEntity stop,
        PortfolioEntity portfolio,
        UserEntity actor,
        String sourceIp,
        String corrId
    ) {
        boolean resolved = exec.getExecutionStatus() == PaperEmergencyCloseStatus.COMPLETED
            && exec.getCompletedAtUtc() != null
            && (exec.getFailedOperationsCount() == null || exec.getFailedOperationsCount() == 0)
            && (exec.getUnresolvedOrdersCount() == null || exec.getUnresolvedOrdersCount() == 0)
            && (exec.getUnresolvedPositionsCount() == null || exec.getUnresolvedPositionsCount() == 0);
        if (!resolved) {
            rejectReset(
                actor, stop, "EMERGENCY_CLOSE_UNRESOLVED",
                "Emergency close execution " + exec.getExternalUuid() + " for portfolio "
                    + portfolio.getExternalUuid() + " is not cleanly COMPLETED (status=" + exec.getExecutionStatus()
                    + ", failedOps=" + exec.getFailedOperationsCount()
                    + ", unresolvedOrders=" + exec.getUnresolvedOrdersCount()
                    + ", unresolvedPositions=" + exec.getUnresolvedPositionsCount() + ").",
                sourceIp, corrId
            );
        }
    }

    private void rejectReset(
        UserEntity actor,
        EmergencyStopEventEntity stop,
        String errorCode,
        String message,
        String sourceIp,
        String corrId
    ) {
        recordRejectedResetAudit(actor, stop, errorCode, message, sourceIp, corrId);
        throw new BusinessRuleViolationException(errorCode, message);
    }

    private void recordRejectedResetAudit(
        UserEntity actor,
        EmergencyStopEventEntity stop,
        String errorCode,
        String reason,
        String sourceIp,
        String corrId
    ) {
        requiresNewTxTemplate.executeWithoutResult(st ->
            securityAuditService.recordSecurityAndAudit(
                actor, AuditActorType.USER, null,
                "EMERGENCY_STOP_RESET_REJECTED", SecurityEventSeverity.WARNING, SecurityEventOutcome.BLOCKED,
                "EMERGENCY_STOP", stop.getExternalUuid().toString(),
                RiskCalculationSupport.truncate("Emergency stop reset rejected [" + errorCode + "]: " + reason, 500),
                Map.of("isActive", true),
                Map.of("isActive", true, "rejectedCode", errorCode),
                sourceIp, corrId
            )
        );
    }

    private static void enforceResetCallerAuthority(Long actorUserId) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) {
            throw new UnauthorizedOperationException(
                "EMERGENCY_STOP_RESET_UNAUTHENTICATED",
                "Authenticated security context is required to reset an emergency stop."
            );
        }
        boolean hasKillSwitchReset = auth.getAuthorities() != null
            && auth.getAuthorities().stream()
                .anyMatch(a -> RbacConstants.PERM_KILL_SWITCH_RESET.equals(a.getAuthority()));
        if (!hasKillSwitchReset) {
            throw new UnauthorizedOperationException(
                "KILL_SWITCH_RESET_REQUIRED",
                "KILL_SWITCH_RESET permission is required to reset an emergency stop."
            );
        }
        if (auth.getPrincipal() instanceof AuthenticatedUserPrincipal p && !p.userId().equals(actorUserId)) {
            throw new UnauthorizedOperationException(
                "ACTOR_MISMATCH",
                "Authenticated user principal does not match actorUserId."
            );
        }
    }

    private static boolean hasEffectiveAuthority(String authority) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.isAuthenticated() && auth.getAuthorities() != null
            && auth.getAuthorities().stream().anyMatch(a -> authority.equals(a.getAuthority()));
    }

    private static boolean resolveEffectiveAuditRead(boolean requestedCanAuditRead) {
        if (!requestedCanAuditRead) {
            return false;
        }
        return hasEffectiveAuthority(RbacConstants.PERM_AUDIT_READ);
    }

    private record StopLockTarget(Long portfolioId, EmergencyStopScope scope) {
    }

    private record ResetVerificationEvidence(
        String reconciliationRunUuid,
        Instant reconciledAtUtc,
        String closeExecutionUuid,
        int verifiedPaperPortfoliosCount,
        List<String> verifiedReconciliationUuids
    ) {
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('RISK_READ')")
    public PagedData<EmergencyStopResponse> listEmergencyStops(
        UUID portfolioUuid,
        Long actorUserId,
        boolean canAuditRead,
        Pageable pageable
    ) {
        Page<EmergencyStopEventEntity> page;
        if (portfolioUuid != null) {
            PortfolioEntity portfolio = portfolioRepository.findByExternalUuid(portfolioUuid)
                .orElseThrow(() -> new ResourceNotFoundException("Portfolio was not found."));
            RiskCalculationSupport.enforceReadable(
                portfolio, actorUserId, canAuditRead, "You do not have permission to view this portfolio's emergency stops."
            );
            page = emergencyStopRepository.findByPortfolio_IdOrderByTriggeredAtUtcDescIdDesc(portfolio.getId(), pageable);
        } else if (canAuditRead) {
            page = emergencyStopRepository.findAllByOrderByTriggeredAtUtcDescIdDesc(pageable);
        } else {
            throw new UnauthorizedOperationException(
                "AUDIT_READ_REQUIRED",
                "Platform-wide emergency stop inspection requires AUDIT_READ or portfolioUuid filter."
            );
        }
        return PagedData.fromPage(page, this::toResponse);
    }

    private EmergencyStopResponse toResponse(EmergencyStopEventEntity e) {
        if (e.getPortfolio() != null) {
            Hibernate.initialize(e.getPortfolio());
        }
        if (e.getTriggeredByUser() != null) {
            Hibernate.initialize(e.getTriggeredByUser());
        }
        if (e.getResetByUser() != null) {
            Hibernate.initialize(e.getResetByUser());
        }
        return new EmergencyStopResponse(
            MappingSupport.toUuidString(e.getExternalUuid()),
            e.getPortfolio() == null ? null : MappingSupport.toUuidString(e.getPortfolio().getExternalUuid()),
            e.getScope(),
            e.getTriggerSource(),
            Boolean.TRUE.equals(e.getIsActive()),
            e.getCancelledOrdersCount() == null ? 0 : e.getCancelledOrdersCount(),
            e.getReason(),
            e.getTriggeredByUser() == null ? null : e.getTriggeredByUser().getUsername(),
            e.getResetByUser() == null ? null : e.getResetByUser().getUsername(),
            MappingSupport.preserveUtc(e.getTriggeredAtUtc()),
            MappingSupport.preserveUtc(e.getResetAtUtc())
        );
    }
}
