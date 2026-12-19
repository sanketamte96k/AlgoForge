package com.algoforge.service.strategy;

import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.exception.ResourceNotFoundException;
import com.algoforge.common.exception.UnauthorizedOperationException;
import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.entity.StrategyEntity;
import com.algoforge.entity.StrategyLifecycleEventEntity;
import com.algoforge.entity.StrategyParameterEntity;
import com.algoforge.entity.StrategyVersionEntity;
import com.algoforge.entity.UserEntity;
import com.algoforge.entity.ValidationApprovalEntity;
import com.algoforge.entity.ValidationResultEntity;
import com.algoforge.entity.ValidationRunEntity;
import com.algoforge.enums.ApprovalDecision;
import com.algoforge.enums.AuditActorType;
import com.algoforge.enums.BacktestStatus;
import com.algoforge.enums.QualificationStatus;
import com.algoforge.enums.SecurityEventOutcome;
import com.algoforge.enums.SecurityEventSeverity;
import com.algoforge.enums.StrategyLifecycleState;
import com.algoforge.enums.ValidationOutcome;
import com.algoforge.repository.BacktestRunRepository;
import com.algoforge.repository.StrategyLifecycleEventRepository;
import com.algoforge.repository.StrategyParameterRepository;
import com.algoforge.repository.StrategyRepository;
import com.algoforge.repository.StrategyVersionRepository;
import com.algoforge.repository.UserRepository;
import com.algoforge.repository.ValidationApprovalRepository;
import com.algoforge.repository.ValidationResultRepository;
import com.algoforge.repository.ValidationRunRepository;
import com.algoforge.service.audit.SecurityAuditService;
import com.algoforge.service.identity.RbacConstants;
import com.algoforge.service.strategy.dto.StrategyDtos.ApproveLiveStrategyRequest;
import com.algoforge.service.strategy.dto.StrategyDtos.LifecycleTransitionRuleResponse;
import com.algoforge.service.strategy.dto.StrategyDtos.StrategyVersionResponse;
import com.algoforge.service.strategy.dto.StrategyDtos.TransitionLifecycleRequest;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Enforces the approved AlgoForge strategy version lifecycle state machine:
 * {@code DEVELOPMENT -> BACKTESTING -> VALIDATION -> PAPER_TRADING -> MANUAL_APPROVAL_PENDING
 * -> LIVE_APPROVED -> LIVE_ACTIVE -> PAUSED/RETIRED}.
 * Verifies stage prerequisites, RBAC permissions, independent live approval (anti-self-approval),
 * immutability locking, disabled Delta Exchange guardrails, and append-only lifecycle & audit records.
 */
@Service
public class StrategyLifecycleService {

    private final StrategyRepository strategyRepository;
    private final StrategyVersionRepository strategyVersionRepository;
    private final StrategyParameterRepository strategyParameterRepository;
    private final StrategyLifecycleEventRepository lifecycleEventRepository;
    private final BacktestRunRepository backtestRunRepository;
    private final ValidationRunRepository validationRunRepository;
    private final ValidationResultRepository validationResultRepository;
    private final ValidationApprovalRepository validationApprovalRepository;
    private final UserRepository userRepository;
    private final SecurityAuditService securityAuditService;
    private final Clock utcClock;
    private final boolean deltaExchangeEnabled;

    public StrategyLifecycleService(
        StrategyRepository strategyRepository,
        StrategyVersionRepository strategyVersionRepository,
        StrategyParameterRepository strategyParameterRepository,
        StrategyLifecycleEventRepository lifecycleEventRepository,
        BacktestRunRepository backtestRunRepository,
        ValidationRunRepository validationRunRepository,
        ValidationResultRepository validationResultRepository,
        ValidationApprovalRepository validationApprovalRepository,
        UserRepository userRepository,
        SecurityAuditService securityAuditService,
        Clock utcClock,
        @Value("${algoforge.exchange.delta-india.enabled:false}") boolean deltaExchangeEnabled
    ) {
        this.strategyRepository = strategyRepository;
        this.strategyVersionRepository = strategyVersionRepository;
        this.strategyParameterRepository = strategyParameterRepository;
        this.lifecycleEventRepository = lifecycleEventRepository;
        this.backtestRunRepository = backtestRunRepository;
        this.validationRunRepository = validationRunRepository;
        this.validationResultRepository = validationResultRepository;
        this.validationApprovalRepository = validationApprovalRepository;
        this.userRepository = userRepository;
        this.securityAuditService = securityAuditService;
        this.utcClock = utcClock;
        this.deltaExchangeEnabled = deltaExchangeEnabled;
    }

    @Transactional
    @PreAuthorize("hasAuthority('LIVE_APPROVE')")
    public StrategyVersionResponse approveForLive(
        UUID strategyUuid,
        UUID versionUuid,
        ApproveLiveStrategyRequest request,
        Long actorUserId,
        Collection<? extends GrantedAuthority> authorities,
        String sourceIp,
        String correlationId
    ) {
        return transitionLifecycle(
            strategyUuid,
            versionUuid,
            new TransitionLifecycleRequest(
                StrategyLifecycleState.LIVE_APPROVED,
                request.justification(),
                request.twoFactorVerified()
            ),
            actorUserId,
            authorities,
            sourceIp,
            correlationId
        );
    }

    @Transactional
    @PreAuthorize("hasAnyAuthority('STRATEGY_WRITE','RESEARCH_EXECUTE','STRATEGY_DEPLOY_PAPER','LIVE_APPROVE','KILL_SWITCH_TRIGGER','LIVE_EXECUTION_CONTROL')")
    public StrategyVersionResponse transitionLifecycle(
        UUID strategyUuid,
        UUID versionUuid,
        TransitionLifecycleRequest request,
        Long actorUserId,
        Collection<? extends GrantedAuthority> authorities,
        String sourceIp,
        String correlationId
    ) {
        // Canonical lock order: strategies -> strategy_versions
        StrategyEntity strategy = strategyRepository.findByExternalUuidForUpdate(strategyUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Strategy was not found."));
        StrategyVersionEntity version = strategyVersionRepository.findByExternalUuidForUpdate(versionUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Strategy version was not found."));
        if (!version.getStrategy().getId().equals(strategy.getId())) {
            throw new ResourceNotFoundException("Strategy version does not belong to the requested strategy.");
        }

        if (strategy.getArchivedAtUtc() != null) {
            throw new BusinessRuleViolationException(
                "STRATEGY_ARCHIVED",
                "Cannot transition lifecycle state on an archived strategy."
            );
        }

        StrategyLifecycleState fromState = version.getLifecycleState();
        StrategyLifecycleState toState = request.targetState();
        if (fromState == StrategyLifecycleState.RETIRED) {
            throw new BusinessRuleViolationException(
                "RETIRED_STRATEGY_STATE_FINAL",
                "Retired strategy versions cannot be reactivated; fork a new version instead."
            );
        }
        if (fromState == toState) {
            throw new BusinessRuleViolationException(
                "INVALID_LIFECYCLE_TRANSITION",
                "Strategy version is already in state " + fromState + "."
            );
        }

        Set<String> grantedAuthorities = authorities == null
            ? Set.of()
            : authorities.stream().map(GrantedAuthority::getAuthority).collect(Collectors.toSet());
        UserEntity actor = userRepository.findById(actorUserId)
            .orElseThrow(() -> new UnauthorizedOperationException("Authenticated user account was not found."));

        Instant now = utcClock.instant();
        validateTransitionPermissionsAndPrerequisites(
            strategy,
            version,
            fromState,
            toState,
            request,
            actor,
            grantedAuthorities,
            now
        );

        if (!Boolean.TRUE.equals(version.getIsImmutable()) && toState != StrategyLifecycleState.DEVELOPMENT) {
            version.setIsImmutable(Boolean.TRUE);
            version.setLockedAtUtc(now);
        }

        version.setLifecycleState(toState);
        StrategyVersionEntity saved = strategyVersionRepository.saveAndFlush(version);

        String safeCorrelationId = StrategyMapper.resolveCorrelationId(correlationId);
        StrategyLifecycleEventEntity event = new StrategyLifecycleEventEntity();
        event.setExternalUuid(UuidV7Generator.generate());
        event.setStrategyVersion(saved);
        event.setActorUser(actor);
        event.setFromState(fromState.name());
        event.setToState(toState.name());
        event.setReason(request.reason().trim());
        event.setCorrelationId(safeCorrelationId);
        event.setOccurredAtUtc(now);
        lifecycleEventRepository.saveAndFlush(event);

        String auditEventType = toState == StrategyLifecycleState.RETIRED
            ? "STRATEGY_VERSION_RETIRED"
            : "STRATEGY_LIFECYCLE_TRANSITIONED";
        SecurityEventSeverity severity =
            (toState == StrategyLifecycleState.LIVE_APPROVED || toState == StrategyLifecycleState.RETIRED
                || toState == StrategyLifecycleState.PAUSED)
                ? SecurityEventSeverity.WARNING
                : SecurityEventSeverity.INFO;

        securityAuditService.recordSecurityAndAudit(
            actor,
            AuditActorType.USER,
            null,
            auditEventType,
            severity,
            SecurityEventOutcome.SUCCESS,
            "StrategyVersion",
            saved.getExternalUuid().toString(),
            "Transitioned version " + saved.getVersionSemver() + " from " + fromState + " to " + toState,
            Map.of("lifecycleState", fromState.name()),
            Map.of("lifecycleState", toState.name(), "reason", request.reason().trim()),
            sourceIp,
            safeCorrelationId
        );

        List<StrategyParameterEntity> params =
            strategyParameterRepository.findByStrategyVersion_IdOrderByParamKeyAscIdAsc(saved.getId());
        return StrategyMapper.toVersionResponse(StrategyMapper.initializeVersion(saved), params);
    }

    private void validateTransitionPermissionsAndPrerequisites(
        StrategyEntity strategy,
        StrategyVersionEntity version,
        StrategyLifecycleState fromState,
        StrategyLifecycleState toState,
        TransitionLifecycleRequest request,
        UserEntity actor,
        Set<String> grantedAuthorities,
        Instant now
    ) {
        if (toState == StrategyLifecycleState.RETIRED) {
            requireAnyPermission(grantedAuthorities, Set.of(RbacConstants.PERM_STRATEGY_WRITE));
            StrategyMapper.enforceOwner(strategy, actor.getId());
            if (fromState == StrategyLifecycleState.LIVE_ACTIVE) {
                throw new BusinessRuleViolationException(
                    "LIVE_VERSION_MUST_BE_PAUSED",
                    "Pause an active live strategy version before retiring it."
                );
            }
            return;
        }

        if (toState == StrategyLifecycleState.PAUSED) {
            if (fromState != StrategyLifecycleState.PAPER_TRADING
                && fromState != StrategyLifecycleState.LIVE_APPROVED
                && fromState != StrategyLifecycleState.LIVE_ACTIVE) {
                throw new BusinessRuleViolationException(
                    "INVALID_LIFECYCLE_TRANSITION",
                    "Only PAPER_TRADING, LIVE_APPROVED, or LIVE_ACTIVE versions can be paused."
                );
            }
            boolean hasKillSwitch = grantedAuthorities.contains(RbacConstants.PERM_KILL_SWITCH_TRIGGER);
            if (!hasKillSwitch) {
                requireAnyPermission(grantedAuthorities, Set.of(RbacConstants.PERM_STRATEGY_WRITE));
                StrategyMapper.enforceOwner(strategy, actor.getId());
            }
            return;
        }

        switch (fromState) {
            case DEVELOPMENT -> {
                if (toState != StrategyLifecycleState.BACKTESTING) {
                    throw invalidTransition(fromState, toState);
                }
                requireAnyPermission(
                    grantedAuthorities,
                    Set.of(RbacConstants.PERM_STRATEGY_WRITE, RbacConstants.PERM_RESEARCH_EXECUTE)
                );
                StrategyMapper.enforceOwner(strategy, actor.getId());
            }
            case BACKTESTING -> {
                if (toState != StrategyLifecycleState.VALIDATION) {
                    throw invalidTransition(fromState, toState);
                }
                requireAnyPermission(grantedAuthorities, Set.of(RbacConstants.PERM_RESEARCH_EXECUTE));
                StrategyMapper.enforceOwner(strategy, actor.getId());
                if (backtestRunRepository.findByStrategyVersion_IdAndStatusOrderByCreatedAtUtcDescIdDesc(
                    version.getId(), BacktestStatus.COMPLETED, PageRequest.of(0, 1)
                ).isEmpty()) {
                    throw new BusinessRuleViolationException(
                        "BACKTEST_REQUIRED_FOR_VALIDATION",
                        "At least one COMPLETED backtest run is required before entering VALIDATION."
                    );
                }
            }
            case VALIDATION -> {
                if (toState != StrategyLifecycleState.PAPER_TRADING) {
                    throw invalidTransition(fromState, toState);
                }
                requireAnyPermission(grantedAuthorities, Set.of(RbacConstants.PERM_STRATEGY_DEPLOY_PAPER));
                StrategyMapper.enforceOwner(strategy, actor.getId());
                if (!isEligibleForPaperDeployment(version.getId())) {
                    throw new BusinessRuleViolationException(
                        "VALIDATION_PASS_REQUIRED",
                        "A qualifying validation run (PASS or Stages A-C completed) is required before deploying to PAPER_TRADING."
                    );
                }
            }
            case PAPER_TRADING -> {
                if (toState != StrategyLifecycleState.MANUAL_APPROVAL_PENDING) {
                    throw invalidTransition(fromState, toState);
                }
                requireAnyPermission(grantedAuthorities, Set.of(RbacConstants.PERM_STRATEGY_DEPLOY_PAPER));
                StrategyMapper.enforceOwner(strategy, actor.getId());
                if (validationResultRepository.findByStrategyVersion_IdAndEligibleForManualLiveReview(
                    version.getId(), Boolean.TRUE
                ).isEmpty()) {
                    throw new BusinessRuleViolationException(
                        "LIVE_REVIEW_ELIGIBILITY_REQUIRED",
                        "Strategy version must satisfy qualifying validation thresholds before requesting manual live review."
                    );
                }
            }
            case MANUAL_APPROVAL_PENDING -> {
                if (toState != StrategyLifecycleState.LIVE_APPROVED) {
                    throw invalidTransition(fromState, toState);
                }
                handleManualLiveApproval(strategy, version, request, actor, grantedAuthorities, now);
            }
            case LIVE_APPROVED -> {
                if (toState != StrategyLifecycleState.LIVE_ACTIVE) {
                    throw invalidTransition(fromState, toState);
                }
                requireAnyPermission(grantedAuthorities, Set.of(RbacConstants.PERM_LIVE_EXECUTION_CONTROL));
                if (!deltaExchangeEnabled) {
                    throw new BusinessRuleViolationException(
                        "LIVE_EXCHANGE_DISABLED",
                        "Live deployment is blocked while Delta Exchange integration is disabled."
                    );
                }
                if (validationApprovalRepository.findByStrategyVersion_IdAndApprovalDecisionOrderByDecidedAtUtcDescIdDesc(
                    version.getId(), ApprovalDecision.APPROVED, PageRequest.of(0, 1)
                ).isEmpty()) {
                    throw new BusinessRuleViolationException(
                        "MANUAL_APPROVAL_REQUIRED",
                        "Verified independent manual live approval is required before live activation."
                    );
                }
            }
            case PAUSED -> {
                if (toState != StrategyLifecycleState.PAPER_TRADING) {
                    throw invalidTransition(fromState, toState);
                }
                requireAnyPermission(grantedAuthorities, Set.of(RbacConstants.PERM_STRATEGY_DEPLOY_PAPER));
                StrategyMapper.enforceOwner(strategy, actor.getId());
                if (!isEligibleForPaperDeployment(version.getId())) {
                    throw new BusinessRuleViolationException(
                        "VALIDATION_PASS_REQUIRED",
                        "Cannot resume PAPER_TRADING without a qualifying validation run."
                    );
                }
            }
            default -> throw invalidTransition(fromState, toState);
        }
    }

    private void handleManualLiveApproval(
        StrategyEntity strategy,
        StrategyVersionEntity version,
        TransitionLifecycleRequest request,
        UserEntity actor,
        Set<String> grantedAuthorities,
        Instant now
    ) {
        requireAnyPermission(grantedAuthorities, Set.of(RbacConstants.PERM_LIVE_APPROVE));

        if (actor.getId().equals(strategy.getOwnerUser().getId())
            || actor.getId().equals(version.getCreatedBy().getId())) {
            throw new UnauthorizedOperationException(
                "SELF_APPROVAL_FORBIDDEN",
                "Strategy owners or version authors cannot approve their own strategy for live deployment."
            );
        }

        List<ValidationResultEntity> eligibleResults = validationResultRepository
            .findByStrategyVersion_IdAndEligibleForManualLiveReview(version.getId(), Boolean.TRUE);
        if (eligibleResults.isEmpty()) {
            throw new BusinessRuleViolationException(
                "LIVE_REVIEW_ELIGIBILITY_REQUIRED",
                "Cannot approve for live deployment without a qualifying PASS validation result."
            );
        }

        boolean hasExistingApproval = validationApprovalRepository
            .findByStrategyVersion_IdAndApprovalDecisionOrderByDecidedAtUtcDescIdDesc(
                version.getId(), ApprovalDecision.APPROVED, PageRequest.of(0, 5)
            ).stream()
            .anyMatch(app -> Boolean.TRUE.equals(app.getTwoFactorVerified())
                && !app.getApprovedByUser().getId().equals(strategy.getOwnerUser().getId())
                && !app.getApprovedByUser().getId().equals(version.getCreatedBy().getId()));

        if (!hasExistingApproval) {
            if (!Boolean.TRUE.equals(request.twoFactorVerified())) {
                throw new BusinessRuleViolationException(
                    "TWO_FACTOR_APPROVAL_REQUIRED",
                    "Two-factor verification is required for manual live approval."
                );
            }
            ValidationApprovalEntity approval = new ValidationApprovalEntity();
            approval.setExternalUuid(UuidV7Generator.generate());
            approval.setValidationRun(eligibleResults.get(0).getValidationRun());
            approval.setStrategyVersion(version);
            approval.setApprovedByUser(actor);
            approval.setApprovalDecision(ApprovalDecision.APPROVED);
            approval.setTwoFactorVerified(Boolean.TRUE);
            approval.setJustification(request.reason().trim());
            approval.setDecidedAtUtc(now);
            validationApprovalRepository.saveAndFlush(approval);
        }
    }

    private boolean isEligibleForPaperDeployment(Long versionId) {
        Instant now = utcClock.instant();
        List<ValidationRunEntity> recentRuns = validationRunRepository
            .findByStrategyVersion_IdOrderByCreatedAtUtcDescIdDesc(versionId, PageRequest.of(0, 1))
            .getContent();
        if (recentRuns.isEmpty()) {
            return false;
        }
        ValidationRunEntity latest = recentRuns.get(0);
        if (latest.getExpiresAtUtc() != null && latest.getExpiresAtUtc().isBefore(now)) {
            return false;
        }
        QualificationStatus qStatus = latest.getQualificationStatus();
        if (qStatus == QualificationStatus.PENDING_PAPER_TRADING
            || qStatus == QualificationStatus.PAPER_TRADING_IN_PROGRESS
            || qStatus == QualificationStatus.READY_FOR_INDEPENDENT_REVIEW
            || qStatus == QualificationStatus.APPROVED_FOR_DEPLOYMENT_REVIEW) {
            return true;
        }
        return latest.getOverallOutcome() == ValidationOutcome.PASS
            && qStatus == QualificationStatus.NOT_SUBMITTED;
    }

    private static void requireAnyPermission(Set<String> grantedAuthorities, Set<String> requiredAny) {
        for (String required : requiredAny) {
            if (grantedAuthorities.contains(required)) {
                return;
            }
        }
        throw new AccessDeniedException("Missing required strategy RBAC permission.");
    }

    private static BusinessRuleViolationException invalidTransition(
        StrategyLifecycleState fromState,
        StrategyLifecycleState toState
    ) {
        return new BusinessRuleViolationException(
            "INVALID_LIFECYCLE_TRANSITION",
            "Lifecycle transition from " + fromState + " to " + toState + " is not permitted."
        );
    }

    @PreAuthorize("hasAuthority('STRATEGY_READ')")
    public List<LifecycleTransitionRuleResponse> listTransitionRules() {
        return List.of(
            new LifecycleTransitionRuleResponse(
                StrategyLifecycleState.DEVELOPMENT,
                List.of(StrategyLifecycleState.BACKTESTING, StrategyLifecycleState.RETIRED),
                false
            ),
            new LifecycleTransitionRuleResponse(
                StrategyLifecycleState.BACKTESTING,
                List.of(StrategyLifecycleState.VALIDATION, StrategyLifecycleState.RETIRED),
                false
            ),
            new LifecycleTransitionRuleResponse(
                StrategyLifecycleState.VALIDATION,
                List.of(StrategyLifecycleState.PAPER_TRADING, StrategyLifecycleState.RETIRED),
                false
            ),
            new LifecycleTransitionRuleResponse(
                StrategyLifecycleState.PAPER_TRADING,
                List.of(StrategyLifecycleState.MANUAL_APPROVAL_PENDING, StrategyLifecycleState.PAUSED, StrategyLifecycleState.RETIRED),
                false
            ),
            new LifecycleTransitionRuleResponse(
                StrategyLifecycleState.MANUAL_APPROVAL_PENDING,
                List.of(StrategyLifecycleState.LIVE_APPROVED, StrategyLifecycleState.RETIRED),
                false
            ),
            new LifecycleTransitionRuleResponse(
                StrategyLifecycleState.LIVE_APPROVED,
                List.of(StrategyLifecycleState.LIVE_ACTIVE, StrategyLifecycleState.PAUSED, StrategyLifecycleState.RETIRED),
                false
            ),
            new LifecycleTransitionRuleResponse(
                StrategyLifecycleState.LIVE_ACTIVE,
                List.of(StrategyLifecycleState.PAUSED),
                true
            ),
            new LifecycleTransitionRuleResponse(
                StrategyLifecycleState.PAUSED,
                List.of(StrategyLifecycleState.PAPER_TRADING, StrategyLifecycleState.RETIRED),
                false
            ),
            new LifecycleTransitionRuleResponse(
                StrategyLifecycleState.RETIRED,
                List.of(),
                false
            )
        );
    }
}
