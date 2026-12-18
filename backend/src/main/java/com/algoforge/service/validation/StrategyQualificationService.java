package com.algoforge.service.validation;

import com.algoforge.common.api.PagedData;
import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.exception.ResourceNotFoundException;
import com.algoforge.common.exception.UnauthorizedOperationException;
import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.entity.BacktestConfigurationEntity;
import com.algoforge.entity.BacktestMetricsEntity;
import com.algoforge.entity.BacktestRiskEventEntity;
import com.algoforge.entity.BacktestRunEntity;
import com.algoforge.entity.OutOfSampleResultEntity;
import com.algoforge.entity.PaperPositionEntity;
import com.algoforge.entity.PaperTradingSessionEntity;
import com.algoforge.entity.PortfolioEntity;
import com.algoforge.entity.PortfolioTransactionEntity;
import com.algoforge.entity.RiskViolationEntity;
import com.algoforge.entity.StrategyEntity;
import com.algoforge.entity.StrategyVersionEntity;
import com.algoforge.entity.UserEntity;
import com.algoforge.entity.ValidationApprovalEntity;
import com.algoforge.entity.ValidationCheckEntity;
import com.algoforge.entity.ValidationEvidenceEntity;
import com.algoforge.entity.ValidationFailureEntity;
import com.algoforge.entity.ValidationResultEntity;
import com.algoforge.entity.ValidationRunEntity;
import com.algoforge.entity.ValidationStateTransitionEntity;
import com.algoforge.entity.WalkForwardRunEntity;
import com.algoforge.enums.AccountScope;
import com.algoforge.enums.ApprovalDecision;
import com.algoforge.enums.AuditActorType;
import com.algoforge.enums.BacktestRunMode;
import com.algoforge.enums.BacktestStatus;
import com.algoforge.enums.NotificationCategory;
import com.algoforge.enums.PortfolioTransactionEntryType;
import com.algoforge.enums.QualificationStatus;
import com.algoforge.enums.RiskEventSeverity;
import com.algoforge.enums.SecurityEventOutcome;
import com.algoforge.enums.SecurityEventSeverity;
import com.algoforge.enums.ValidationOutcome;
import com.algoforge.enums.ValidationStage;
import com.algoforge.repository.BacktestConfigurationRepository;
import com.algoforge.repository.BacktestMetricsRepository;
import com.algoforge.repository.BacktestRiskEventRepository;
import com.algoforge.repository.BacktestRunRepository;
import com.algoforge.repository.OutOfSampleResultRepository;
import com.algoforge.repository.PaperPositionRepository;
import com.algoforge.repository.PaperTradingSessionRepository;
import com.algoforge.repository.PortfolioRepository;
import com.algoforge.repository.PortfolioTransactionRepository;
import com.algoforge.repository.RiskViolationRepository;
import com.algoforge.repository.StrategyVersionRepository;
import com.algoforge.repository.UserRepository;
import com.algoforge.repository.ValidationApprovalRepository;
import com.algoforge.repository.ValidationCheckRepository;
import com.algoforge.repository.ValidationEvidenceRepository;
import com.algoforge.repository.ValidationFailureRepository;
import com.algoforge.repository.ValidationResultRepository;
import com.algoforge.repository.ValidationRunRepository;
import com.algoforge.repository.ValidationStateTransitionRepository;
import com.algoforge.repository.WalkForwardRunRepository;
import com.algoforge.service.audit.SecurityAuditService;
import com.algoforge.service.execution.paper.PaperTradingReconciliationService;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.PaperReconciliationReportResponse;
import com.algoforge.service.notification.NotificationService;
import com.algoforge.service.notification.dto.NotificationDtos.CreateNotificationCommand;
import com.algoforge.service.validation.AcceptanceGateEvaluator.FailureSpec;
import com.algoforge.service.validation.AcceptanceGateEvaluator.GateDecision;
import com.algoforge.service.validation.AcceptanceGateEvaluator.PaperComputedStats;
import com.algoforge.service.validation.AcceptanceGateEvaluator.PaperEvidenceInput;
import com.algoforge.service.validation.AcceptanceGateEvaluator.QualificationEvaluationOutput;
import com.algoforge.service.validation.AcceptanceGateEvaluator.QualificationEvidenceInput;
import com.algoforge.service.validation.dto.StrategyValidationDtos.CreateQualificationRunRequest;
import com.algoforge.service.validation.dto.StrategyValidationDtos.PaperQualificationProgressResponse;
import com.algoforge.service.validation.dto.StrategyValidationDtos.QualificationGateResponse;
import com.algoforge.service.validation.dto.StrategyValidationDtos.QualificationRunResponse;
import com.algoforge.service.validation.dto.StrategyValidationDtos.ReviewQualificationRequest;
import com.algoforge.service.validation.dto.StrategyValidationDtos.StageResultSummaryResponse;
import com.algoforge.service.validation.dto.StrategyValidationDtos.StrategyQualificationStatusResponse;
import com.algoforge.service.validation.dto.StrategyValidationDtos.SuspendQualificationRequest;
import com.algoforge.service.validation.dto.StrategyValidationDtos.ValidationApprovalResponse;
import com.algoforge.service.validation.dto.StrategyValidationDtos.ValidationEvidenceResponse;
import com.algoforge.service.validation.dto.StrategyValidationDtos.ValidationFailureResponse;
import com.algoforge.service.validation.dto.StrategyValidationDtos.ValidationTransitionResponse;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Authoritative Java orchestrator for Phase 16.4.3.7 Strategy Validation &amp; Qualification.
 * Evaluates immutable strategy versions across Backtest, Out-of-Sample, Walk-Forward,
 * and 60-day / 50-trade Paper Trading stages without altering live execution privileges.
 */
@Service
public class StrategyQualificationService {

    public static final String ENGINE_VERSION = "16.4.3.7-v1";
    private static final int STREAM_BATCH = 200;
    private static final Set<String> ALLOWED_INITIAL_CAPITAL_REF_TYPES = Set.of(
        "MANUAL_ADJUSTMENT",
        "PAPER_TRADING_SESSION",
        "INITIAL_CAPITAL"
    );

    private final StrategyVersionRepository strategyVersionRepository;
    private final UserRepository userRepository;
    private final BacktestRunRepository backtestRunRepository;
    private final BacktestConfigurationRepository backtestConfigRepository;
    private final BacktestMetricsRepository backtestMetricsRepository;
    private final BacktestRiskEventRepository backtestRiskEventRepository;
    private final WalkForwardRunRepository walkForwardRunRepository;
    private final OutOfSampleResultRepository oosResultRepository;
    private final PortfolioRepository portfolioRepository;
    private final PortfolioTransactionRepository portfolioTransactionRepository;
    private final PaperTradingSessionRepository paperSessionRepository;
    private final PaperPositionRepository paperPositionRepository;
    private final RiskViolationRepository riskViolationRepository;
    private final PaperTradingReconciliationService paperReconciliationService;
    private final ValidationRunRepository validationRunRepository;
    private final ValidationCheckRepository validationCheckRepository;
    private final ValidationResultRepository validationResultRepository;
    private final ValidationEvidenceRepository validationEvidenceRepository;
    private final ValidationFailureRepository validationFailureRepository;
    private final ValidationApprovalRepository validationApprovalRepository;
    private final ValidationStateTransitionRepository stateTransitionRepository;
    private final AcceptanceGateEvaluator gateEvaluator;
    private final SecurityAuditService securityAuditService;
    private final NotificationService notificationService;
    private final ObjectMapper objectMapper;
    private final Clock utcClock;

    public StrategyQualificationService(
        StrategyVersionRepository strategyVersionRepository,
        UserRepository userRepository,
        BacktestRunRepository backtestRunRepository,
        BacktestConfigurationRepository backtestConfigRepository,
        BacktestMetricsRepository backtestMetricsRepository,
        BacktestRiskEventRepository backtestRiskEventRepository,
        WalkForwardRunRepository walkForwardRunRepository,
        OutOfSampleResultRepository oosResultRepository,
        PortfolioRepository portfolioRepository,
        PortfolioTransactionRepository portfolioTransactionRepository,
        PaperTradingSessionRepository paperSessionRepository,
        PaperPositionRepository paperPositionRepository,
        RiskViolationRepository riskViolationRepository,
        PaperTradingReconciliationService paperReconciliationService,
        ValidationRunRepository validationRunRepository,
        ValidationCheckRepository validationCheckRepository,
        ValidationResultRepository validationResultRepository,
        ValidationEvidenceRepository validationEvidenceRepository,
        ValidationFailureRepository validationFailureRepository,
        ValidationApprovalRepository validationApprovalRepository,
        ValidationStateTransitionRepository stateTransitionRepository,
        AcceptanceGateEvaluator gateEvaluator,
        SecurityAuditService securityAuditService,
        NotificationService notificationService,
        ObjectMapper objectMapper,
        Clock utcClock
    ) {
        this.strategyVersionRepository = strategyVersionRepository;
        this.userRepository = userRepository;
        this.backtestRunRepository = backtestRunRepository;
        this.backtestConfigRepository = backtestConfigRepository;
        this.backtestMetricsRepository = backtestMetricsRepository;
        this.backtestRiskEventRepository = backtestRiskEventRepository;
        this.walkForwardRunRepository = walkForwardRunRepository;
        this.oosResultRepository = oosResultRepository;
        this.portfolioRepository = portfolioRepository;
        this.portfolioTransactionRepository = portfolioTransactionRepository;
        this.paperSessionRepository = paperSessionRepository;
        this.paperPositionRepository = paperPositionRepository;
        this.riskViolationRepository = riskViolationRepository;
        this.paperReconciliationService = paperReconciliationService;
        this.validationRunRepository = validationRunRepository;
        this.validationCheckRepository = validationCheckRepository;
        this.validationResultRepository = validationResultRepository;
        this.validationEvidenceRepository = validationEvidenceRepository;
        this.validationFailureRepository = validationFailureRepository;
        this.validationApprovalRepository = validationApprovalRepository;
        this.stateTransitionRepository = stateTransitionRepository;
        this.gateEvaluator = gateEvaluator;
        this.securityAuditService = securityAuditService;
        this.notificationService = notificationService;
        this.objectMapper = objectMapper;
        this.utcClock = utcClock;
    }

    @Transactional
    @PreAuthorize("hasAuthority('RESEARCH_EXECUTE')")
    public QualificationRunResponse createAndEvaluateRun(
        CreateQualificationRunRequest request,
        Long actorUserId,
        String sourceIp,
        String correlationId
    ) {
        String corrId = resolveCorrelationId(correlationId);
        String idempKey = normalizeIdempotencyKey(request.idempotencyKey());
        if (idempKey != null && actorUserId != null) {
            Optional<ValidationRunEntity> existing =
                validationRunRepository.findByInitiatedBy_IdAndIdempotencyKey(actorUserId, idempKey);
            if (existing.isPresent()) {
                return toRunResponse(existing.get(), true);
            }
        }

        StrategyVersionEntity version = strategyVersionRepository.findByExternalUuid(request.strategyVersionUuid())
            .orElseThrow(() -> new ResourceNotFoundException("Strategy version was not found."));
        StrategyEntity strategy = version.getStrategy();
        if (strategy.getArchivedAtUtc() != null) {
            throw new BusinessRuleViolationException(
                "STRATEGY_ARCHIVED",
                "Cannot qualify an archived strategy."
            );
        }

        UserEntity actor = actorUserId == null
            ? strategy.getOwnerUser()
            : userRepository.findById(actorUserId)
                .orElseThrow(() -> new UnauthorizedOperationException("Initiating user was not found."));

        // Resolve & isolate evidence inputs strictly to this strategy version
        BacktestRunEntity btRun = resolveBacktestRun(request.backtestRunUuid(), version, false);
        BacktestRunEntity oosRun = resolveBacktestRun(request.oosBacktestRunUuid(), version, true);
        if (btRun != null && oosRun != null && Objects.equals(btRun.getId(), oosRun.getId())) {
            throw new BusinessRuleViolationException(
                "OOS_REUSE_FORBIDDEN",
                "Out-of-sample qualification cannot reuse the in-sample backtest run."
            );
        }

        WalkForwardRunEntity wfRun = resolveWalkForwardRun(request.walkForwardRunUuid(), version);
        PortfolioEntity paperPortfolio = resolvePaperPortfolio(request.paperPortfolioUuid(), version, actor);

        BacktestConfigurationEntity btConfig = btRun != null ? backtestConfigRepository.findByBacktestRun_Id(btRun.getId()).orElse(null) : null;
        BacktestMetricsEntity btMetrics = btRun != null ? backtestMetricsRepository.findByBacktestRun_Id(btRun.getId()).orElse(null) : null;
        List<BacktestRiskEventEntity> btRiskEvents = btRun != null
            ? backtestRiskEventRepository.findByBacktestRun_IdOrderByEventTimeUtcAscIdAsc(btRun.getId(), PageRequest.of(0, 200)).getContent()
            : List.of();
        boolean btQualityIssue = hasCriticalDataQualityFlags(btMetrics);

        BacktestConfigurationEntity oosConfig = oosRun != null ? backtestConfigRepository.findByBacktestRun_Id(oosRun.getId()).orElse(null) : null;
        BacktestMetricsEntity oosMetrics = oosRun != null ? backtestMetricsRepository.findByBacktestRun_Id(oosRun.getId()).orElse(null) : null;
        List<BacktestRiskEventEntity> oosRiskEvents = oosRun != null
            ? backtestRiskEventRepository.findByBacktestRun_IdOrderByEventTimeUtcAscIdAsc(oosRun.getId(), PageRequest.of(0, 200)).getContent()
            : List.of();
        boolean oosQualityIssue = hasCriticalDataQualityFlags(oosMetrics);

        List<OutOfSampleResultEntity> wfFolds = wfRun != null
            ? oosResultRepository.findByWalkForwardRun_IdOrderByFoldIndexAsc(wfRun.getId())
            : List.of();

        Instant now = utcClock.instant();
        PaperEvidenceInput paperInput = collectPaperEvidence(version, paperPortfolio, now);

        QualificationEvaluationOutput eval = gateEvaluator.evaluate(new QualificationEvidenceInput(
            version, btRun, btConfig, btMetrics, btRiskEvents, btQualityIssue,
            oosRun, oosConfig, oosMetrics, oosRiskEvents, oosQualityIssue,
            wfRun, wfFolds, paperInput, now
        ));

        ValidationStage stage = deriveValidationStage(eval.qualificationStatus());
        ValidationRunEntity run = new ValidationRunEntity();
        run.setExternalUuid(UuidV7Generator.generate());
        run.setStrategyVersion(version);
        run.setBacktestRun(btRun);
        run.setOosBacktestRun(oosRun);
        run.setWalkForwardRun(wfRun);
        run.setPaperPortfolio(paperPortfolio);
        run.setInitiatedBy(actor);
        run.setValidationStage(stage);
        run.setOverallOutcome(eval.overallOutcome());
        run.setQualificationStatus(eval.qualificationStatus());
        run.setStrategySpecHash(version.getSpecSha256());
        run.setEngineVersion(ENGINE_VERSION);
        run.setCorrelationId(corrId);
        run.setIdempotencyKey(idempKey);
        run.setSummaryDetail(truncate(eval.summaryDetail(), 500));
        run.setEvidenceStartUtc(resolveEvidenceStart(btConfig, oosConfig, paperInput));
        run.setEvidenceEndUtc(resolveEvidenceEnd(btConfig, oosConfig, now));
        if (request.expiresInDays() != null) {
            run.setExpiresAtUtc(now.plus(request.expiresInDays(), ChronoUnit.DAYS));
        }
        if (eval.qualificationStatus() == QualificationStatus.READY_FOR_INDEPENDENT_REVIEW
            || eval.overallOutcome() == ValidationOutcome.FAIL) {
            run.setCompletedAtUtc(now);
        }
        ValidationRunEntity savedRun = validationRunRepository.saveAndFlush(run);

        // Persist deterministic Acceptance Gates + Failures + Evidence + Results + Transition
        Map<String, ValidationCheckEntity> savedChecksByCode = new LinkedHashMap<>();
        for (GateDecision gate : eval.gates()) {
            ValidationCheckEntity chk = new ValidationCheckEntity();
            chk.setValidationRun(savedRun);
            chk.setCheckCode(truncate(gate.code(), 48));
            chk.setCheckName(truncate(gate.name(), 120));
            chk.setGateStage(gate.stage());
            chk.setThresholdValue(truncate(gate.requiredThreshold(), 64));
            chk.setObservedValue(truncate(gate.observedValue(), 64));
            chk.setCheckOutcome(gate.outcome());
            chk.setDetail(truncate(gate.detail(), 500));
            chk.setEvidenceSource(truncate(gate.evidenceSource(), 120));
            chk.setEvaluatedAtUtc(now);
            ValidationCheckEntity persistedCheck = validationCheckRepository.saveAndFlush(chk);
            savedChecksByCode.put(gate.code(), persistedCheck);
        }

        for (FailureSpec fail : eval.failures()) {
            ValidationFailureEntity fe = new ValidationFailureEntity();
            fe.setValidationRun(savedRun);
            fe.setValidationCheck(savedChecksByCode.get(fail.gateCode()));
            fe.setFailureCode(truncate(fail.failureCode(), 48));
            fe.setSeverity(fail.severity());
            fe.setReasonDetail(truncate(fail.detail(), 500));
            validationFailureRepository.saveAndFlush(fe);
        }

        String evidenceDigest = persistEvidenceSnapshot(savedRun, eval, btMetrics, oosMetrics, wfRun, paperInput, now);

        ValidationResultEntity vr = new ValidationResultEntity();
        vr.setValidationRun(savedRun);
        vr.setStrategyVersion(version);
        vr.setOverallOutcome(eval.overallOutcome());
        vr.setReqMinPaperDays(AcceptanceGateEvaluator.MIN_PAPER_DAYS);
        vr.setReqMinPaperTrades(AcceptanceGateEvaluator.MIN_PAPER_TRADES);
        vr.setReqMinProfitFactor(AcceptanceGateEvaluator.MIN_PROFIT_FACTOR);
        vr.setReqMaxDrawdownPct(AcceptanceGateEvaluator.MAX_DRAWDOWN_PCT);
        vr.setActualPaperDays(eval.paperStats().actualDays());
        vr.setActualPaperTrades(eval.paperStats().actualCompletedTrades());
        vr.setActualProfitFactor(eval.paperStats().profitFactor());
        vr.setActualMaxDrawdownPct(eval.paperStats().maxDrawdownPct());
        vr.setEligibleForManualLiveReview(eval.eligibleForManualLiveReview());
        if (btMetrics != null) {
            vr.setBtProfitFactor(btMetrics.getProfitFactor());
            vr.setBtMaxDrawdownPct(btMetrics.getMaxDrawdownPct());
            vr.setBtExpectancy(btMetrics.getExpectancyPerTrade());
            vr.setBtTotalTrades(btMetrics.getTotalTrades());
        }
        if (oosMetrics != null) {
            vr.setOosProfitFactor(oosMetrics.getProfitFactor());
            vr.setOosMaxDrawdownPct(oosMetrics.getMaxDrawdownPct());
            vr.setOosExpectancy(oosMetrics.getExpectancyPerTrade());
            vr.setOosTotalTrades(oosMetrics.getTotalTrades());
        }
        if (wfRun != null) {
            vr.setWfStabilityScore(wfRun.getStabilityScore());
            int passedFolds = (int) wfFolds.stream().filter(f -> Boolean.TRUE.equals(f.getPassedFold())).count();
            vr.setWfPassedFolds(passedFolds);
            vr.setWfTotalFolds(wfRun.getFoldCount() != null ? wfRun.getFoldCount().intValue() : wfFolds.size());
        }
        vr.setPaperExpectancy(eval.paperStats().expectancyAfterCosts());
        vr.setPaperReconciled(paperInput != null && paperInput.reconciledWithLedger());
        vr.setPaperCriticalRiskViolations(paperInput != null ? paperInput.unresolvedCriticalRiskViolations() : 0);
        validationResultRepository.saveAndFlush(vr);

        recordTransition(savedRun, QualificationStatus.NOT_SUBMITTED, eval.qualificationStatus(),
            actor, eval.summaryDetail(), evidenceDigest, corrId, now);

        securityAuditService.recordSecurityAndAudit(
            actor,
            AuditActorType.USER,
            null,
            "STRATEGY_QUALIFICATION_EVALUATED",
            eval.overallOutcome() == ValidationOutcome.FAIL ? SecurityEventSeverity.WARNING : SecurityEventSeverity.INFO,
            eval.overallOutcome() == ValidationOutcome.FAIL ? SecurityEventOutcome.FAILURE : SecurityEventOutcome.SUCCESS,
            "ValidationRun",
            savedRun.getExternalUuid().toString(),
            "Evaluated qualification for " + strategy.getName() + " v" + version.getVersionSemver() + ": " + eval.qualificationStatus(),
            null,
            Map.of(
                "qualificationStatus", eval.qualificationStatus().name(),
                "overallOutcome", eval.overallOutcome().name(),
                "eligibleForDeploymentReview", eval.eligibleForManualLiveReview(),
                "evidenceHash", evidenceDigest
            ),
            sourceIp,
            corrId
        );

        emitQualificationNotifications(savedRun, actor, eval, corrId);
        return toRunResponse(savedRun, true);
    }

    @Transactional
    @PreAuthorize("hasAuthority('STRATEGY_VALIDATION_REVIEW')")
    public QualificationRunResponse reviewRun(
        UUID runUuid,
        ReviewQualificationRequest request,
        Long reviewerUserId,
        String sourceIp,
        String correlationId
    ) {
        String corrId = resolveCorrelationId(correlationId);
        ValidationRunEntity run = validationRunRepository.findByExternalUuidForUpdate(runUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Validation run was not found."));
        StrategyVersionEntity version = run.getStrategyVersion();
        StrategyEntity strategy = version.getStrategy();

        UserEntity reviewer = reviewerUserId == null
            ? null
            : userRepository.findById(reviewerUserId)
                .orElseThrow(() -> new UnauthorizedOperationException("Reviewer user account not found."));
        if (reviewer == null) {
            throw new UnauthorizedOperationException("Authenticated reviewer account is required.");
        }

        // Strict independent review: authors, owners, and run initiators cannot self-approve
        if (Objects.equals(reviewer.getId(), strategy.getOwnerUser().getId())
            || Objects.equals(reviewer.getId(), version.getCreatedBy().getId())
            || (run.getInitiatedBy() != null && Objects.equals(reviewer.getId(), run.getInitiatedBy().getId()))) {
            throw new UnauthorizedOperationException(
                "SELF_REVIEW_FORBIDDEN",
                "Strategy authors, owners, or qualification initiators cannot independently review their own strategy."
            );
        }

        if (!run.getQualificationStatus().canBeReviewed()) {
            throw new BusinessRuleViolationException(
                "QUALIFICATION_NOT_READY_FOR_REVIEW",
                "Only runs in READY_FOR_INDEPENDENT_REVIEW status can be approved or rejected (current: " + run.getQualificationStatus() + ")."
            );
        }

        Instant now = utcClock.instant();
        if (run.getExpiresAtUtc() != null && run.getExpiresAtUtc().isBefore(now)) {
            throw new BusinessRuleViolationException(
                "QUALIFICATION_EXPIRED",
                "Expired qualification run cannot be approved; re-run qualification."
            );
        }

        ApprovalDecision decision = request.decision();
        if (decision == ApprovalDecision.REVOKED) {
            throw new BusinessRuleViolationException(
                "USE_SUSPEND_FOR_REVOCATION",
                "Use /suspend to revoke or suspend a qualification run."
            );
        }

        if (decision == ApprovalDecision.APPROVED) {
            List<ValidationCheckEntity> checks = validationCheckRepository.findByValidationRun_IdOrderByIdAsc(run.getId());
            boolean anyNotPassed = checks.isEmpty() || checks.stream().anyMatch(c -> c.getCheckOutcome() != ValidationOutcome.PASS);
            if (anyNotPassed || run.getOverallOutcome() != ValidationOutcome.PASS) {
                throw new BusinessRuleViolationException(
                    "SAFETY_GATES_NOT_SATISFIED",
                    "Cannot override failed or incomplete safety acceptance gates."
                );
            }
            if (!Boolean.TRUE.equals(request.twoFactorVerified())) {
                throw new BusinessRuleViolationException(
                    "TWO_FACTOR_REQUIRED",
                    "Two-factor verification flag must be true when approving for deployment review."
                );
            }
        }

        ValidationApprovalEntity approval = new ValidationApprovalEntity();
        approval.setExternalUuid(UuidV7Generator.generate());
        approval.setValidationRun(run);
        approval.setStrategyVersion(version);
        approval.setApprovedByUser(reviewer);
        approval.setApprovalDecision(decision);
        approval.setTwoFactorVerified(Boolean.TRUE.equals(request.twoFactorVerified()));
        approval.setJustification(truncate(request.reason().trim(), 500));
        approval.setDecidedAtUtc(now);
        validationApprovalRepository.saveAndFlush(approval);

        QualificationStatus fromStatus = run.getQualificationStatus();
        QualificationStatus toStatus = decision == ApprovalDecision.APPROVED
            ? QualificationStatus.APPROVED_FOR_DEPLOYMENT_REVIEW
            : QualificationStatus.REJECTED;

        run.setQualificationStatus(toStatus);
        run.setCompletedAtUtc(now);
        run.setSummaryDetail(truncate(request.reason().trim(), 500));
        if (decision == ApprovalDecision.REJECTED) {
            run.setOverallOutcome(ValidationOutcome.FAIL);
            validationResultRepository.findByValidationRun_Id(run.getId()).ifPresent(vr -> {
                vr.setOverallOutcome(ValidationOutcome.FAIL);
                vr.setEligibleForManualLiveReview(Boolean.FALSE);
                validationResultRepository.saveAndFlush(vr);
            });
        }
        validationRunRepository.saveAndFlush(run);

        recordTransition(run, fromStatus, toStatus, reviewer, request.reason().trim(), run.getStrategySpecHash(), corrId, now);

        securityAuditService.recordSecurityAndAudit(
            reviewer,
            AuditActorType.USER,
            null,
            decision == ApprovalDecision.APPROVED ? "QUALIFICATION_APPROVED" : "QUALIFICATION_REJECTED",
            decision == ApprovalDecision.APPROVED ? SecurityEventSeverity.INFO : SecurityEventSeverity.WARNING,
            SecurityEventOutcome.SUCCESS,
            "ValidationRun",
            run.getExternalUuid().toString(),
            "Reviewer decision " + decision + " on " + strategy.getName() + " v" + version.getVersionSemver(),
            Map.of("qualificationStatus", fromStatus.name()),
            Map.of("qualificationStatus", toStatus.name(), "reason", truncate(request.reason().trim(), 255)),
            sourceIp,
            corrId
        );

        String template = decision == ApprovalDecision.APPROVED ? "VALIDATION_APPROVED" : "VALIDATION_REJECTED";
        notifyUser(run.getInitiatedBy(), strategy, version, template,
            decision == ApprovalDecision.APPROVED ? NotificationCategory.INFORMATIONAL : NotificationCategory.WARNING,
            request.reason().trim(), corrId, "val-rev:" + run.getExternalUuid() + ":" + decision);

        return toRunResponse(run, true);
    }

    @Transactional
    @PreAuthorize("hasAnyAuthority('STRATEGY_VALIDATION_REVIEW','KILL_SWITCH_TRIGGER')")
    public QualificationRunResponse suspendRun(
        UUID runUuid,
        SuspendQualificationRequest request,
        Long actorUserId,
        String sourceIp,
        String correlationId
    ) {
        String corrId = resolveCorrelationId(correlationId);
        ValidationRunEntity run = validationRunRepository.findByExternalUuidForUpdate(runUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Validation run was not found."));
        if (!run.getQualificationStatus().canBeSuspended()) {
            throw new BusinessRuleViolationException(
                "INVALID_SUSPEND_STATE",
                "Cannot suspend run in state " + run.getQualificationStatus() + "."
            );
        }
        UserEntity actor = actorUserId == null ? null : userRepository.findById(actorUserId).orElse(null);
        Instant now = utcClock.instant();
        QualificationStatus fromStatus = run.getQualificationStatus();

        // Update run status BEFORE clearing eligibility on validation_results so V17 triggers stay consistent
        run.setQualificationStatus(QualificationStatus.SUSPENDED);
        run.setOverallOutcome(ValidationOutcome.FAIL);
        run.setSuspendedAtUtc(now);
        run.setSuspensionReason(truncate(request.reason().trim(), 500));
        run.setCompletedAtUtc(now);
        validationRunRepository.saveAndFlush(run);

        validationResultRepository.findByValidationRun_Id(run.getId()).ifPresent(vr -> {
            vr.setOverallOutcome(ValidationOutcome.FAIL);
            vr.setEligibleForManualLiveReview(Boolean.FALSE);
            validationResultRepository.saveAndFlush(vr);
        });

        recordTransition(run, fromStatus, QualificationStatus.SUSPENDED, actor, request.reason().trim(),
            run.getStrategySpecHash(), corrId, now);

        StrategyVersionEntity version = run.getStrategyVersion();
        StrategyEntity strategy = version.getStrategy();
        securityAuditService.recordSecurityAndAudit(
            actor,
            AuditActorType.USER,
            null,
            "QUALIFICATION_SUSPENDED",
            SecurityEventSeverity.WARNING,
            SecurityEventOutcome.SUCCESS,
            "ValidationRun",
            run.getExternalUuid().toString(),
            "Suspended qualification for " + strategy.getName() + " v" + version.getVersionSemver(),
            Map.of("qualificationStatus", fromStatus.name()),
            Map.of("qualificationStatus", QualificationStatus.SUSPENDED.name(), "reason", truncate(request.reason().trim(), 255)),
            sourceIp,
            corrId
        );

        notifyUser(run.getInitiatedBy(), strategy, version, "VALIDATION_SUSPENDED",
            NotificationCategory.CRITICAL, request.reason().trim(), corrId, "val-susp:" + run.getExternalUuid());

        return toRunResponse(run, true);
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('RESEARCH_READ')")
    public PagedData<QualificationRunResponse> listRuns(
        UUID strategyVersionUuid,
        QualificationStatus status,
        int page,
        int size
    ) {
        PageRequest pr = PageRequest.of(page, Math.min(size, 100));
        Page<ValidationRunEntity> result;
        if (strategyVersionUuid != null) {
            StrategyVersionEntity v = strategyVersionRepository.findByExternalUuid(strategyVersionUuid)
                .orElseThrow(() -> new ResourceNotFoundException("Strategy version was not found."));
            result = validationRunRepository.findByStrategyVersion_IdOrderByCreatedAtUtcDescIdDesc(v.getId(), pr);
        } else if (status != null) {
            result = validationRunRepository.findByQualificationStatusOrderByCreatedAtUtcDescIdDesc(status, pr);
        } else {
            result = validationRunRepository.findAllByOrderByCreatedAtUtcDescIdDesc(pr);
        }
        return new PagedData<>(
            result.getContent().stream().map(r -> toRunResponse(r, false)).toList(),
            result.getNumber(),
            result.getSize(),
            result.hasNext(),
            result.getTotalElements(),
            result.getTotalPages()
        );
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('RESEARCH_READ')")
    public QualificationRunResponse getRun(UUID runUuid) {
        ValidationRunEntity run = validationRunRepository.findByExternalUuid(runUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Validation run was not found."));
        return toRunResponse(run, true);
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('RESEARCH_READ')")
    public List<QualificationGateResponse> getGates(UUID runUuid) {
        ValidationRunEntity run = validationRunRepository.findByExternalUuid(runUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Validation run was not found."));
        return validationCheckRepository.findByValidationRun_IdOrderByIdAsc(run.getId())
            .stream()
            .map(StrategyQualificationService::toGateResponse)
            .toList();
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('RESEARCH_READ')")
    public PagedData<ValidationEvidenceResponse> getEvidence(UUID runUuid, int page, int size) {
        ValidationRunEntity run = validationRunRepository.findByExternalUuid(runUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Validation run was not found."));
        Page<ValidationEvidenceEntity> p = validationEvidenceRepository
            .findByValidationRun_IdOrderByIdAsc(run.getId(), PageRequest.of(page, Math.min(size, 100)));
        return new PagedData<>(
            p.getContent().stream()
                .map(ev -> new ValidationEvidenceResponse(ev.getEvidenceType(), ev.getPayloadJson(), ev.getPayloadSha256(), ev.getCreatedAtUtc()))
                .toList(),
            p.getNumber(),
            p.getSize(),
            p.hasNext(),
            p.getTotalElements(),
            p.getTotalPages()
        );
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('RESEARCH_READ')")
    public StrategyQualificationStatusResponse getStrategyStatus(UUID strategyUuid) {
        Page<ValidationRunEntity> runs = validationRunRepository
            .findByStrategyVersion_Strategy_ExternalUuidOrderByCreatedAtUtcDescIdDesc(strategyUuid, PageRequest.of(0, 20));
        if (runs.isEmpty()) {
            throw new ResourceNotFoundException("No qualification runs found for strategy " + strategyUuid);
        }
        StrategyEntity strategy = runs.getContent().get(0).getStrategyVersion().getStrategy();
        return new StrategyQualificationStatusResponse(
            strategy.getExternalUuid(),
            strategy.getName(),
            false,
            runs.getContent().stream().map(r -> toRunResponse(r, false)).toList()
        );
    }

    private BacktestRunEntity resolveBacktestRun(UUID runUuid, StrategyVersionEntity version, boolean isOos) {
        BacktestRunEntity found;
        if (runUuid != null) {
            found = backtestRunRepository.findByExternalUuid(runUuid)
                .orElseThrow(() -> new ResourceNotFoundException("Referenced backtest run was not found: " + runUuid));
            if (!Objects.equals(found.getStrategyVersion().getId(), version.getId())) {
                throw new BusinessRuleViolationException(
                    "CROSS_STRATEGY_EVIDENCE_REJECTED",
                    "Backtest run " + runUuid + " does not belong to strategy version " + version.getExternalUuid()
                );
            }
            return found;
        }
        if (isOos) {
            List<BacktestRunEntity> candidates = backtestRunRepository
                .findByStrategyVersion_IdAndStatusOrderByCreatedAtUtcDescIdDesc(
                    version.getId(), BacktestStatus.COMPLETED, PageRequest.of(0, 20)
                )
                .getContent();
            for (BacktestRunEntity candidate : candidates) {
                BacktestConfigurationEntity cfg = backtestConfigRepository.findByBacktestRun_Id(candidate.getId()).orElse(null);
                if (cfg != null && cfg.getRunMode() == BacktestRunMode.OUT_OF_SAMPLE) {
                    return candidate;
                }
            }
            return null;
        }
        return backtestRunRepository.findByStrategyVersion_IdAndStatusOrderByCreatedAtUtcDescIdDesc(
            version.getId(), BacktestStatus.COMPLETED, PageRequest.of(0, 1)
        ).stream().findFirst().orElse(null);
    }

    private WalkForwardRunEntity resolveWalkForwardRun(UUID wfUuid, StrategyVersionEntity version) {
        if (wfUuid != null) {
            WalkForwardRunEntity wf = walkForwardRunRepository.findByExternalUuid(wfUuid)
                .orElseThrow(() -> new ResourceNotFoundException("Walk-forward run was not found: " + wfUuid));
            if (!Objects.equals(wf.getStrategyVersion().getId(), version.getId())) {
                throw new BusinessRuleViolationException(
                    "CROSS_STRATEGY_EVIDENCE_REJECTED",
                    "Walk-forward run does not belong to requested strategy version."
                );
            }
            return wf;
        }
        return walkForwardRunRepository.findByStrategyVersion_IdOrderByCreatedAtUtcDescIdDesc(
            version.getId(), PageRequest.of(0, 1)
        ).stream().findFirst().orElse(null);
    }

    private PortfolioEntity resolvePaperPortfolio(UUID portfolioUuid, StrategyVersionEntity version, UserEntity actor) {
        if (portfolioUuid != null) {
            PortfolioEntity p = portfolioRepository.findByExternalUuid(portfolioUuid)
                .orElseThrow(() -> new ResourceNotFoundException("Paper portfolio was not found."));
            if (p.getAccountScope() != AccountScope.PAPER) {
                throw new BusinessRuleViolationException("PAPER_SCOPE_REQUIRED", "Qualification paper portfolio must have PAPER scope.");
            }
            if (!Objects.equals(p.getUser().getId(), version.getStrategy().getOwnerUser().getId())
                && !Objects.equals(p.getUser().getId(), actor.getId())) {
                throw new BusinessRuleViolationException(
                    "CROSS_ACCOUNT_EVIDENCE_REJECTED",
                    "Paper portfolio does not belong to the strategy owner."
                );
            }
            return p;
        }
        List<PaperTradingSessionEntity> sessions = paperSessionRepository
            .findByStrategyVersion_IdOrderByCreatedAtUtcAscIdAsc(version.getId(), PageRequest.of(0, 1))
            .getContent();
        return sessions.isEmpty() ? null : sessions.get(0).getPortfolio();
    }

    private PaperEvidenceInput collectPaperEvidence(
        StrategyVersionEntity version,
        PortfolioEntity paperPortfolio,
        Instant now
    ) {
        PortfolioEntity resolvedPortfolio = paperPortfolio;
        if (resolvedPortfolio == null) {
            List<PaperTradingSessionEntity> unscopedSessions = streamUnscopedSessions(version.getId());
            List<PaperPositionEntity> unscopedPositions = streamUnscopedPositions(version.getId());
            Map<Long, PortfolioEntity> discovered = new LinkedHashMap<>();
            for (PaperTradingSessionEntity s : unscopedSessions) {
                if (s.getPortfolio() != null) {
                    discovered.putIfAbsent(s.getPortfolio().getId(), s.getPortfolio());
                }
            }
            for (PaperPositionEntity p : unscopedPositions) {
                if (p.getPortfolio() != null) {
                    discovered.putIfAbsent(p.getPortfolio().getId(), p.getPortfolio());
                }
            }
            if (discovered.isEmpty()) {
                return new PaperEvidenceInput(
                    false, false, null, null, null, true, null, null, List.of(), false, null, 0
                );
            }
            if (discovered.size() > 1) {
                return new PaperEvidenceInput(
                    true,
                    false,
                    "PAPER_PORTFOLIO_AMBIGUOUS",
                    "Strategy version has paper activity across multiple portfolios; specify paperPortfolioUuid explicitly.",
                    null,
                    true,
                    null,
                    null,
                    List.of(),
                    false,
                    null,
                    0
                );
            }
            resolvedPortfolio = discovered.values().iterator().next();
        }

        if (resolvedPortfolio.getAccountScope() != AccountScope.PAPER) {
            return new PaperEvidenceInput(
                true, false, "PAPER_SCOPE_REQUIRED",
                "Attributed qualification portfolio must have PAPER scope.",
                null, true, null, null, List.of(), false, null, 0
            );
        }
        if (!"INR".equalsIgnoreCase(resolvedPortfolio.getReportingCurrency())) {
            return new PaperEvidenceInput(
                true, false, "PAPER_CURRENCY_INVALID",
                "Paper qualification requires INR reporting currency, found " + resolvedPortfolio.getReportingCurrency() + ".",
                null, true, null, null, List.of(), false, null, 0
            );
        }
        if (!Objects.equals(resolvedPortfolio.getUser().getId(), version.getStrategy().getOwnerUser().getId())) {
            return new PaperEvidenceInput(
                true, false, "PAPER_OWNERSHIP_MISMATCH",
                "Attributed paper portfolio must belong to the strategy owner.",
                null, true, null, null, List.of(), false, null, 0
            );
        }

        Long portfolioId = resolvedPortfolio.getId();
        Long versionId = version.getId();

        SnapshotWatermarks preWatermarks = captureWatermarks(portfolioId, versionId);
        List<PaperTradingSessionEntity> sessions = streamScopedSessions(portfolioId, versionId);
        List<PaperPositionEntity> positions = streamScopedPositions(portfolioId, versionId);
        List<PortfolioTransactionEntity> portfolioTxs = streamPortfolioTransactions(portfolioId);
        List<RiskViolationEntity> violations = streamStrategyRiskViolations(versionId);
        SnapshotWatermarks postWatermarks = captureWatermarks(portfolioId, versionId);

        SnapshotConsistencyResult snapshotCheck = verifySnapshotConsistency(
            preWatermarks, postWatermarks, sessions, positions, portfolioTxs, portfolioId, versionId
        );

        positions.sort(
            Comparator.comparing(PaperPositionEntity::getOpenedAtUtc, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(PaperPositionEntity::getId)
        );

        Instant firstActivity = sessions.stream()
            .map(PaperTradingSessionEntity::getStartedAtUtc)
            .filter(Objects::nonNull)
            .min(Comparator.naturalOrder())
            .orElse(null);
        Instant firstPos = positions.stream()
            .map(PaperPositionEntity::getOpenedAtUtc)
            .filter(Objects::nonNull)
            .min(Comparator.naturalOrder())
            .orElse(null);
        if (firstPos != null && (firstActivity == null || firstPos.isBefore(firstActivity))) {
            firstActivity = firstPos;
        }

        CapitalResolution capResolution = resolveAuthoritativeInitialInrCapital(portfolioTxs, positions);

        PaperReconciliationReportResponse recon =
            paperReconciliationService.computeReadOnlyReconciliationForQualification(resolvedPortfolio.getExternalUuid());
        boolean reconciled = recon.balanced() && recon.ambiguousOrdersCount() == 0;
        String reconNote = recon.discrepancyNotes().isEmpty() ? null : String.join("; ", recon.discrepancyNotes());

        int unresolvedCritical = (int) violations.stream()
            .filter(v -> v.getRiskEvent() != null
                && v.getRiskEvent().getSeverity() == RiskEventSeverity.CRITICAL
                && v.getRiskEvent().getAcknowledgedByUser() == null)
            .count();

        return new PaperEvidenceInput(
            true,
            capResolution.valid(),
            capResolution.errorCode(),
            capResolution.detail(),
            capResolution.startingCapital(),
            snapshotCheck.consistent(),
            snapshotCheck.detail(),
            firstActivity,
            positions,
            reconciled,
            reconNote,
            unresolvedCritical
        );
    }

    private CapitalResolution resolveAuthoritativeInitialInrCapital(
        List<PortfolioTransactionEntity> portfolioTxs,
        List<PaperPositionEntity> positions
    ) {
        if (portfolioTxs.isEmpty()) {
            return CapitalResolution.invalid(
                "PAPER_CAPITAL_MISSING",
                "No portfolio ledger transactions exist; initial eligible INR PAPER DEPOSIT (>= 10000.00 INR) is required."
            );
        }

        Set<Long> reversedTxIds = new LinkedHashSet<>();
        for (PortfolioTransactionEntity tx : portfolioTxs) {
            if (tx.getEntryType() == PortfolioTransactionEntryType.CORRECTION_REVERSAL && tx.getReversalOfTx() != null) {
                reversedTxIds.add(tx.getReversalOfTx().getId());
            }
        }

        Long firstTradingTxId = null;
        for (PortfolioTransactionEntity tx : portfolioTxs) {
            if (reversedTxIds.contains(tx.getId())) {
                continue;
            }
            PortfolioTransactionEntryType type = tx.getEntryType();
            if (type == PortfolioTransactionEntryType.MARGIN_LOCK
                || type == PortfolioTransactionEntryType.MARGIN_RELEASE
                || type == PortfolioTransactionEntryType.REALIZED_GROSS_PNL
                || type == PortfolioTransactionEntryType.FEE
                || type == PortfolioTransactionEntryType.FUNDING) {
                firstTradingTxId = tx.getId();
                break;
            }
        }

        boolean sawNonInrDeposit = false;
        boolean sawPreTradingNonInrDeposit = false;
        boolean hasPreTradingWithdrawal = false;
        List<PortfolioTransactionEntity> ignoredUnrelatedDeposits = new ArrayList<>();
        List<PortfolioTransactionEntity> eligibleInrDeposits = new ArrayList<>();

        for (PortfolioTransactionEntity tx : portfolioTxs) {
            if (reversedTxIds.contains(tx.getId())
                || tx.getEntryType() == PortfolioTransactionEntryType.CORRECTION_REVERSAL) {
                continue;
            }
            if (tx.getEntryType() == PortfolioTransactionEntryType.WITHDRAWAL
                && (firstTradingTxId == null || tx.getId() < firstTradingTxId)) {
                hasPreTradingWithdrawal = true;
            }
            if (tx.getEntryType() != PortfolioTransactionEntryType.DEPOSIT) {
                continue;
            }
            if (!"INR".equalsIgnoreCase(tx.getSettlementCurrency())) {
                sawNonInrDeposit = true;
                if (firstTradingTxId == null || tx.getId() < firstTradingTxId) {
                    sawPreTradingNonInrDeposit = true;
                }
                continue;
            }
            if (tx.getSignedAmountSettlement() == null
                || tx.getSignedAmountSettlement().compareTo(BigDecimal.ZERO) <= 0) {
                continue;
            }
            if (isTransferOrUnrelatedDeposit(tx)) {
                ignoredUnrelatedDeposits.add(tx);
                continue;
            }
            eligibleInrDeposits.add(tx);
        }

        if (eligibleInrDeposits.isEmpty()) {
            if (sawNonInrDeposit || sawPreTradingNonInrDeposit) {
                return CapitalResolution.invalid(
                    "PAPER_CAPITAL_CURRENCY_INVALID",
                    "Only non-INR deposit transactions exist; an initial eligible INR PAPER DEPOSIT (>= 10000.00 INR) is required."
                );
            }
            if (!ignoredUnrelatedDeposits.isEmpty()) {
                return CapitalResolution.invalid(
                    "PAPER_CAPITAL_UNRELATED_ONLY",
                    "Only transfer or unrelated adjustment deposits exist; an initial eligible INR PAPER DEPOSIT is required."
                );
            }
            return CapitalResolution.invalid(
                "PAPER_CAPITAL_MISSING",
                "No unreversed initial eligible INR PAPER DEPOSIT ledger transaction was found."
            );
        }

        long initKeyedCount = eligibleInrDeposits.stream()
            .filter(d -> d.getIdempotencyKey() != null
                && d.getIdempotencyKey().trim().toLowerCase(Locale.ROOT).startsWith("paper-init-"))
            .count();
        if (initKeyedCount > 1) {
            return CapitalResolution.invalid(
                "PAPER_CAPITAL_AMBIGUOUS",
                "Duplicate paper-init ledger deposits (" + initKeyedCount + ") detected; initial starting capital is ambiguous."
            );
        }

        Instant minPosOpenedAtUtc = positions.stream()
            .map(PaperPositionEntity::getOpenedAtUtc)
            .filter(Objects::nonNull)
            .min(Comparator.naturalOrder())
            .orElse(null);

        List<PortfolioTransactionEntity> preTradingDeposits;
        if (firstTradingTxId != null) {
            final long cutoffId = firstTradingTxId;
            preTradingDeposits = eligibleInrDeposits.stream()
                .filter(d -> d.getId() < cutoffId)
                .toList();
        } else if (eligibleInrDeposits.size() == 1) {
            preTradingDeposits = eligibleInrDeposits;
        } else if (minPosOpenedAtUtc != null) {
            preTradingDeposits = eligibleInrDeposits.stream()
                .filter(d -> d.getOccurredAtUtc() != null && !d.getOccurredAtUtc().isAfter(minPosOpenedAtUtc))
                .toList();
        } else {
            preTradingDeposits = eligibleInrDeposits;
        }

        if (preTradingDeposits.isEmpty()) {
            return CapitalResolution.invalid(
                "PAPER_CAPITAL_AFTER_TRADING",
                "Trading activity occurred before any eligible initial INR PAPER DEPOSIT."
            );
        }
        if (preTradingDeposits.size() > 1) {
            return CapitalResolution.invalid(
                "PAPER_CAPITAL_AMBIGUOUS",
                "Multiple pre-trading INR deposits (" + preTradingDeposits.size()
                    + ") exist; initial starting capital is ambiguous."
            );
        }

        PortfolioTransactionEntity initialDeposit = preTradingDeposits.get(0);
        if (hasPreTradingWithdrawal) {
            return CapitalResolution.invalid(
                "PAPER_CAPITAL_AMBIGUOUS",
                "A withdrawal occurred prior to trading; initial starting capital evidence is inconsistent."
            );
        }
        if (sawPreTradingNonInrDeposit) {
            return CapitalResolution.invalid(
                "PAPER_CAPITAL_CURRENCY_INVALID",
                "A non-INR deposit occurred prior to trading on the INR qualification portfolio."
            );
        }
        boolean unrelatedPrecededInitial = ignoredUnrelatedDeposits.stream()
            .anyMatch(d -> d.getId() < initialDeposit.getId());
        if (unrelatedPrecededInitial) {
            return CapitalResolution.invalid(
                "PAPER_CAPITAL_AMBIGUOUS",
                "A transfer or unrelated deposit preceded the initial INR capital deposit."
            );
        }

        BigDecimal initialAmount = initialDeposit.getSignedAmountSettlement().setScale(8, RoundingMode.HALF_UP);
        if (initialDeposit.getCashBalanceAfter() == null
            || initialDeposit.getCashBalanceAfter().compareTo(initialAmount) != 0) {
            return CapitalResolution.invalid(
                "PAPER_CAPITAL_AMBIGUOUS",
                "Portfolio cash balance prior to the initial eligible INR deposit was non-zero or inconsistent."
            );
        }
        if (initialAmount.compareTo(AcceptanceGateEvaluator.MIN_PAPER_STARTING_CAPITAL) < 0) {
            return new CapitalResolution(
                false,
                initialAmount,
                "PAPER_CAPITAL_BELOW_MINIMUM",
                "Initial eligible INR PAPER DEPOSIT (" + initialAmount.setScale(2, RoundingMode.HALF_UP)
                    + " INR) is below required 10000.00 INR minimum."
            );
        }
        return CapitalResolution.valid(initialAmount);
    }

    private static boolean isTransferOrUnrelatedDeposit(PortfolioTransactionEntity tx) {
        String refType = tx.getReferenceEntityType();
        if (refType != null && !refType.isBlank()) {
            String upper = refType.trim().toUpperCase(Locale.ROOT);
            if (!ALLOWED_INITIAL_CAPITAL_REF_TYPES.contains(upper)) {
                return true;
            }
        }
        String idemp = tx.getIdempotencyKey();
        if (idemp != null) {
            String lower = idemp.trim().toLowerCase(Locale.ROOT);
            if (lower.startsWith("transfer:")
                || lower.startsWith("internal-transfer:")
                || lower.contains("-transfer-")) {
                return true;
            }
        }
        return false;
    }

    SnapshotWatermarks captureWatermarks(Long portfolioId, Long strategyVersionId) {
        return new SnapshotWatermarks(
            paperSessionRepository.countByPortfolio_IdAndStrategyVersion_Id(portfolioId, strategyVersionId),
            paperSessionRepository.findMaxIdByPortfolioAndStrategyVersion(portfolioId, strategyVersionId),
            paperSessionRepository.findMaxUpdatedAtUtcByPortfolioAndStrategyVersion(portfolioId, strategyVersionId),
            paperPositionRepository.countByPortfolio_IdAndStrategyVersion_Id(portfolioId, strategyVersionId),
            paperPositionRepository.findMaxIdByPortfolioAndStrategyVersion(portfolioId, strategyVersionId),
            paperPositionRepository.findMaxUpdatedAtUtcByPortfolioAndStrategyVersion(portfolioId, strategyVersionId),
            portfolioTransactionRepository.countByPortfolio_Id(portfolioId),
            portfolioTransactionRepository.findMaxIdByPortfolio(portfolioId)
        );
    }

    public static SnapshotConsistencyResult verifySnapshotConsistency(
        SnapshotWatermarks pre,
        SnapshotWatermarks post,
        List<PaperTradingSessionEntity> sessions,
        List<PaperPositionEntity> positions,
        List<PortfolioTransactionEntity> txs,
        Long expectedPortfolioId,
        Long expectedStrategyVersionId
    ) {
        if (!Objects.equals(pre, post)) {
            return new SnapshotConsistencyResult(
                false,
                "Concurrent modification detected during paginated paper evidence scan (pre/post watermark mismatch)."
            );
        }
        if (sessions.size() != post.sessionCount()
            || positions.size() != post.positionCount()
            || txs.size() != post.transactionCount()) {
            return new SnapshotConsistencyResult(
                false,
                "Paginated evidence count does not match snapshot count (sessions="
                    + sessions.size() + "/" + post.sessionCount()
                    + ", positions=" + positions.size() + "/" + post.positionCount()
                    + ", transactions=" + txs.size() + "/" + post.transactionCount() + ")."
            );
        }
        for (PaperTradingSessionEntity s : sessions) {
            if (s.getPortfolio() == null || !Objects.equals(s.getPortfolio().getId(), expectedPortfolioId)
                || s.getStrategyVersion() == null || !Objects.equals(s.getStrategyVersion().getId(), expectedStrategyVersionId)) {
                return new SnapshotConsistencyResult(false, "Session attribution mismatch during evidence verification.");
            }
        }
        for (PaperPositionEntity p : positions) {
            if (p.getPortfolio() == null || !Objects.equals(p.getPortfolio().getId(), expectedPortfolioId)
                || p.getStrategyVersion() == null || !Objects.equals(p.getStrategyVersion().getId(), expectedStrategyVersionId)) {
                return new SnapshotConsistencyResult(false, "Position attribution mismatch during evidence verification.");
            }
            if (p.getPaperTradingSession() != null) {
                if (p.getPaperTradingSession().getPortfolio() == null
                    || !Objects.equals(p.getPaperTradingSession().getPortfolio().getId(), expectedPortfolioId)
                    || p.getPaperTradingSession().getStrategyVersion() == null
                    || !Objects.equals(p.getPaperTradingSession().getStrategyVersion().getId(), expectedStrategyVersionId)) {
                    return new SnapshotConsistencyResult(false, "Position-to-session attribution mismatch during evidence verification.");
                }
            }
        }
        return new SnapshotConsistencyResult(true, null);
    }

    private List<PaperTradingSessionEntity> streamUnscopedSessions(Long strategyVersionId) {
        Map<Long, PaperTradingSessionEntity> byId = new LinkedHashMap<>();
        long afterId = 0L;
        while (true) {
            Slice<PaperTradingSessionEntity> slice = paperSessionRepository
                .findByStrategyVersion_IdAndIdGreaterThanOrderByIdAsc(
                    strategyVersionId, afterId, PageRequest.of(0, STREAM_BATCH)
                );
            List<PaperTradingSessionEntity> batch = slice.getContent();
            if (batch.isEmpty()) {
                break;
            }
            for (PaperTradingSessionEntity s : batch) {
                byId.putIfAbsent(s.getId(), s);
                afterId = s.getId();
            }
            if (!slice.hasNext()) {
                break;
            }
        }
        return new ArrayList<>(byId.values());
    }

    private List<PaperPositionEntity> streamUnscopedPositions(Long strategyVersionId) {
        Map<Long, PaperPositionEntity> byId = new LinkedHashMap<>();
        long afterId = 0L;
        while (true) {
            Slice<PaperPositionEntity> slice = paperPositionRepository
                .findByStrategyVersion_IdAndIdGreaterThanOrderByIdAsc(
                    strategyVersionId, afterId, PageRequest.of(0, STREAM_BATCH)
                );
            List<PaperPositionEntity> batch = slice.getContent();
            if (batch.isEmpty()) {
                break;
            }
            for (PaperPositionEntity p : batch) {
                byId.putIfAbsent(p.getId(), p);
                afterId = p.getId();
            }
            if (!slice.hasNext()) {
                break;
            }
        }
        return new ArrayList<>(byId.values());
    }

    private List<PaperTradingSessionEntity> streamScopedSessions(Long portfolioId, Long strategyVersionId) {
        Map<Long, PaperTradingSessionEntity> byId = new LinkedHashMap<>();
        long afterId = 0L;
        while (true) {
            Slice<PaperTradingSessionEntity> slice = paperSessionRepository
                .findByPortfolio_IdAndStrategyVersion_IdAndIdGreaterThanOrderByIdAsc(
                    portfolioId, strategyVersionId, afterId, PageRequest.of(0, STREAM_BATCH)
                );
            List<PaperTradingSessionEntity> batch = slice.getContent();
            if (batch.isEmpty()) {
                break;
            }
            for (PaperTradingSessionEntity s : batch) {
                byId.putIfAbsent(s.getId(), s);
                afterId = s.getId();
            }
            if (!slice.hasNext()) {
                break;
            }
        }
        return new ArrayList<>(byId.values());
    }

    private List<PaperPositionEntity> streamScopedPositions(Long portfolioId, Long strategyVersionId) {
        Map<Long, PaperPositionEntity> byId = new LinkedHashMap<>();
        long afterId = 0L;
        while (true) {
            Slice<PaperPositionEntity> slice = paperPositionRepository
                .findByPortfolio_IdAndStrategyVersion_IdAndIdGreaterThanOrderByIdAsc(
                    portfolioId, strategyVersionId, afterId, PageRequest.of(0, STREAM_BATCH)
                );
            List<PaperPositionEntity> batch = slice.getContent();
            if (batch.isEmpty()) {
                break;
            }
            for (PaperPositionEntity p : batch) {
                byId.putIfAbsent(p.getId(), p);
                afterId = p.getId();
            }
            if (!slice.hasNext()) {
                break;
            }
        }
        return new ArrayList<>(byId.values());
    }

    private List<PortfolioTransactionEntity> streamPortfolioTransactions(Long portfolioId) {
        Map<Long, PortfolioTransactionEntity> byId = new LinkedHashMap<>();
        long afterId = 0L;
        while (true) {
            Slice<PortfolioTransactionEntity> slice = portfolioTransactionRepository
                .findByPortfolio_IdAndIdGreaterThanOrderByIdAsc(
                    portfolioId, afterId, PageRequest.of(0, STREAM_BATCH)
                );
            List<PortfolioTransactionEntity> batch = slice.getContent();
            if (batch.isEmpty()) {
                break;
            }
            for (PortfolioTransactionEntity tx : batch) {
                byId.putIfAbsent(tx.getId(), tx);
                afterId = tx.getId();
            }
            if (!slice.hasNext()) {
                break;
            }
        }
        return new ArrayList<>(byId.values());
    }

    private List<RiskViolationEntity> streamStrategyRiskViolations(Long strategyVersionId) {
        Map<Long, RiskViolationEntity> byId = new LinkedHashMap<>();
        long afterId = 0L;
        while (true) {
            Slice<RiskViolationEntity> slice = riskViolationRepository
                .findByStrategyVersion_IdAndIdGreaterThanOrderByIdAsc(
                    strategyVersionId, afterId, PageRequest.of(0, STREAM_BATCH)
                );
            List<RiskViolationEntity> batch = slice.getContent();
            if (batch.isEmpty()) {
                break;
            }
            for (RiskViolationEntity rv : batch) {
                byId.putIfAbsent(rv.getId(), rv);
                afterId = rv.getId();
            }
            if (!slice.hasNext()) {
                break;
            }
        }
        return new ArrayList<>(byId.values());
    }

    public record SnapshotWatermarks(
        long sessionCount,
        long sessionMaxId,
        Instant sessionMaxUpdatedAtUtc,
        long positionCount,
        long positionMaxId,
        Instant positionMaxUpdatedAtUtc,
        long transactionCount,
        long transactionMaxId
    ) {
    }

    public record SnapshotConsistencyResult(boolean consistent, String detail) {
    }

    private record CapitalResolution(
        boolean valid,
        BigDecimal startingCapital,
        String errorCode,
        String detail
    ) {
        static CapitalResolution valid(BigDecimal startingCapital) {
            return new CapitalResolution(true, startingCapital, null, null);
        }

        static CapitalResolution invalid(String errorCode, String detail) {
            return new CapitalResolution(false, null, errorCode, detail);
        }
    }

    private boolean hasCriticalDataQualityFlags(BacktestMetricsEntity metrics) {
        if (metrics == null || metrics.getAnalyticsDetailJson() == null || metrics.getAnalyticsDetailJson().isBlank()) {
            return false;
        }
        try {
            JsonNode root = objectMapper.readTree(metrics.getAnalyticsDetailJson());
            JsonNode flags = root.path("dataQualityFlags");
            if (flags.isArray()) {
                for (JsonNode flag : flags) {
                    String f = flag.asString("").toUpperCase();
                    if (f.contains("CRITICAL") || f.contains("MISSING") || f.contains("GAP") || f.contains("CORRUPT") || f.contains("LOOKAHEAD")) {
                        return true;
                    }
                }
            }
            return false;
        } catch (Exception ex) {
            return false;
        }
    }

    private String persistEvidenceSnapshot(
        ValidationRunEntity run,
        QualificationEvaluationOutput eval,
        BacktestMetricsEntity btMetrics,
        BacktestMetricsEntity oosMetrics,
        WalkForwardRunEntity wfRun,
        PaperEvidenceInput paperInput,
        Instant now
    ) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("engineVersion", ENGINE_VERSION);
        payload.put("strategyVersionUuid", run.getStrategyVersion().getExternalUuid().toString());
        payload.put("strategySpecHash", run.getStrategySpecHash());
        payload.put("backtestRunUuid", run.getBacktestRun() != null ? run.getBacktestRun().getExternalUuid().toString() : null);
        payload.put("oosBacktestRunUuid", run.getOosBacktestRun() != null ? run.getOosBacktestRun().getExternalUuid().toString() : null);
        payload.put("walkForwardRunUuid", wfRun != null ? wfRun.getExternalUuid().toString() : null);
        payload.put("paperDays", eval.paperStats().actualDays());
        payload.put("paperTrades", eval.paperStats().actualCompletedTrades());
        payload.put("paperReconciled", paperInput != null && paperInput.reconciledWithLedger());
        payload.put("paperCapitalValid", paperInput != null && paperInput.capitalValid());
        payload.put("paperStartingCapitalInr", paperInput != null ? paperInput.startingCapital() : null);
        payload.put("paperNetPnlInr", eval.paperStats().totalNetPnl());
        payload.put("paperNetReturnPct", eval.paperStats().netReturnPct());
        payload.put("paperSnapshotConsistent", paperInput != null && paperInput.snapshotConsistent());
        payload.put("btProfitFactor", btMetrics != null ? btMetrics.getProfitFactor() : null);
        payload.put("oosProfitFactor", oosMetrics != null ? oosMetrics.getProfitFactor() : null);
        payload.put("qualificationStatus", eval.qualificationStatus().name());
        payload.put("evaluatedAtUtc", now.toString());

        String json;
        try {
            json = objectMapper.writeValueAsString(payload);
        } catch (Exception ex) {
            json = "{\"error\":\"serialization_fallback\"}";
        }
        String sha256 = sha256Hex(json);

        ValidationEvidenceEntity ev = new ValidationEvidenceEntity();
        ev.setValidationRun(run);
        ev.setEvidenceType("QUALIFICATION_SNAPSHOT");
        ev.setPayloadJson(json);
        ev.setPayloadSha256(sha256);
        validationEvidenceRepository.saveAndFlush(ev);
        return sha256;
    }

    private void recordTransition(
        ValidationRunEntity run,
        QualificationStatus fromStatus,
        QualificationStatus toStatus,
        UserEntity actor,
        String reason,
        String evidenceHash,
        String corrId,
        Instant now
    ) {
        ValidationStateTransitionEntity tr = new ValidationStateTransitionEntity();
        tr.setExternalUuid(UuidV7Generator.generate());
        tr.setValidationRun(run);
        tr.setFromStatus(fromStatus);
        tr.setToStatus(toStatus);
        tr.setActorUser(actor);
        tr.setReason(truncate(reason, 500));
        tr.setEvidenceHash(evidenceHash);
        tr.setCorrelationId(corrId);
        tr.setTransitionedAtUtc(now);
        stateTransitionRepository.saveAndFlush(tr);
    }

    private void emitQualificationNotifications(
        ValidationRunEntity run,
        UserEntity actor,
        QualificationEvaluationOutput eval,
        String corrId
    ) {
        StrategyVersionEntity version = run.getStrategyVersion();
        StrategyEntity strategy = version.getStrategy();
        UserEntity recipient = actor != null ? actor : strategy.getOwnerUser();

        notifyUser(recipient, strategy, version, "VALIDATION_QUALIFICATION_STARTED",
            NotificationCategory.INFORMATIONAL, "Evaluation initialized.", corrId, "val-start:" + run.getExternalUuid());

        switch (eval.qualificationStatus()) {
            case BACKTEST_FAILED -> notifyUser(recipient, strategy, version, "VALIDATION_BACKTEST_FAILED",
                NotificationCategory.WARNING, eval.summaryDetail(), corrId, "val-bt-fail:" + run.getExternalUuid());
            case OUT_OF_SAMPLE_FAILED -> notifyUser(recipient, strategy, version, "VALIDATION_OOS_FAILED",
                NotificationCategory.WARNING, eval.summaryDetail(), corrId, "val-oos-fail:" + run.getExternalUuid());
            case WALK_FORWARD_FAILED -> notifyUser(recipient, strategy, version, "VALIDATION_WALK_FORWARD_FAILED",
                NotificationCategory.WARNING, eval.summaryDetail(), corrId, "val-wf-fail:" + run.getExternalUuid());
            case PENDING_PAPER_TRADING, PAPER_TRADING_IN_PROGRESS -> notifyUser(recipient, strategy, version, "VALIDATION_PAPER_STARTED",
                NotificationCategory.INFORMATIONAL, eval.summaryDetail(), corrId, "val-paper-start:" + run.getExternalUuid());
            case READY_FOR_INDEPENDENT_REVIEW -> {
                notifyUser(recipient, strategy, version, "VALIDATION_PAPER_COMPLETED",
                    NotificationCategory.INFORMATIONAL, eval.summaryDetail(), corrId, "val-paper-done:" + run.getExternalUuid());
                notifyUser(recipient, strategy, version, "VALIDATION_REVIEW_REQUESTED",
                    NotificationCategory.INFORMATIONAL, eval.summaryDetail(), corrId, "val-rev-req:" + run.getExternalUuid());
            }
            default -> {
                if (eval.overallOutcome() == ValidationOutcome.FAIL) {
                    notifyUser(recipient, strategy, version, "STRATEGY_VALIDATION_FAILED",
                        NotificationCategory.WARNING, eval.summaryDetail(), corrId, "val-fail:" + run.getExternalUuid());
                }
            }
        }
    }

    private void notifyUser(
        UserEntity recipient,
        StrategyEntity strategy,
        StrategyVersionEntity version,
        String templateCode,
        NotificationCategory category,
        String reason,
        String corrId,
        String idempKey
    ) {
        if (recipient == null) {
            return;
        }
        try {
            notificationService.createNotification(new CreateNotificationCommand(
                recipient.getId(),
                templateCode,
                category,
                "STRATEGY",
                null,
                null,
                Map.of(
                    "strategyName", truncate(strategy.getName() + " v" + version.getVersionSemver(), 120),
                    "reason", truncate(reason != null ? reason : "See qualification detail.", 220)
                ),
                Map.of("strategyVersionUuid", version.getExternalUuid().toString()),
                truncate(idempKey, 128),
                corrId,
                version.getExternalUuid(),
                null,
                null,
                null,
                null
            ));
        } catch (RuntimeException ignored) {
            // Notification delivery issues must never silently alter authoritative qualification outcome
        }
    }

    private QualificationRunResponse toRunResponse(ValidationRunEntity run, boolean includeDetails) {
        StrategyVersionEntity version = run.getStrategyVersion();
        StrategyEntity strategy = version.getStrategy();
        ValidationResultEntity vr = validationResultRepository.findByValidationRun_Id(run.getId()).orElse(null);

        PaperQualificationProgressResponse paperProg = vr == null ? null : new PaperQualificationProgressResponse(
            vr.getReqMinPaperDays(),
            vr.getActualPaperDays(),
            vr.getReqMinPaperTrades(),
            vr.getActualPaperTrades(),
            vr.getActualProfitFactor(),
            vr.getActualMaxDrawdownPct(),
            vr.getPaperExpectancy(),
            Boolean.TRUE.equals(vr.getPaperReconciled()),
            vr.getPaperCriticalRiskViolations() != null ? vr.getPaperCriticalRiskViolations() : 0,
            run.getPaperPortfolio() != null ? run.getPaperPortfolio().getExternalUuid() : null
        );

        StageResultSummaryResponse summary = vr == null ? null : new StageResultSummaryResponse(
            vr.getBtProfitFactor(),
            vr.getBtMaxDrawdownPct(),
            vr.getBtExpectancy(),
            vr.getBtTotalTrades(),
            vr.getOosProfitFactor(),
            vr.getOosMaxDrawdownPct(),
            vr.getOosExpectancy(),
            vr.getOosTotalTrades(),
            vr.getWfStabilityScore(),
            vr.getWfPassedFolds(),
            vr.getWfTotalFolds(),
            paperProg,
            Boolean.TRUE.equals(vr.getEligibleForManualLiveReview())
        );

        List<QualificationGateResponse> gates = includeDetails
            ? validationCheckRepository.findByValidationRun_IdOrderByIdAsc(run.getId()).stream()
                .map(StrategyQualificationService::toGateResponse).toList()
            : List.of();
        List<ValidationFailureResponse> failures = includeDetails
            ? validationFailureRepository.findByValidationRun_IdOrderByIdAsc(run.getId()).stream()
                .map(f -> new ValidationFailureResponse(f.getFailureCode(), f.getSeverity(), f.getReasonDetail(), f.getCreatedAtUtc()))
                .toList()
            : List.of();
        List<ValidationTransitionResponse> transitions = includeDetails
            ? stateTransitionRepository.findByValidationRun_IdOrderByTransitionedAtUtcAscIdAsc(run.getId()).stream()
                .map(t -> new ValidationTransitionResponse(
                    t.getExternalUuid(), t.getFromStatus(), t.getToStatus(),
                    t.getActorUser() != null ? t.getActorUser().getUsername() : "system",
                    t.getReason(), t.getEvidenceHash(), t.getCorrelationId(), t.getTransitionedAtUtc()))
                .toList()
            : List.of();
        List<ValidationApprovalResponse> approvals = includeDetails
            ? validationApprovalRepository.findByValidationRun_Id(run.getId()).stream()
                .map(a -> new ValidationApprovalResponse(
                    a.getExternalUuid(), a.getApprovalDecision(), Boolean.TRUE.equals(a.getTwoFactorVerified()),
                    a.getApprovedByUser().getUsername(), a.getJustification(), a.getDecidedAtUtc()))
                .toList()
            : List.of();

        return new QualificationRunResponse(
            run.getExternalUuid(),
            strategy.getExternalUuid(),
            version.getExternalUuid(),
            strategy.getName(),
            version.getVersionSemver(),
            run.getStrategySpecHash() != null ? run.getStrategySpecHash() : version.getSpecSha256(),
            run.getValidationStage(),
            run.getOverallOutcome(),
            run.getQualificationStatus(),
            run.getEngineVersion(),
            run.getCorrelationId(),
            run.getIdempotencyKey(),
            run.getBacktestRun() != null ? run.getBacktestRun().getExternalUuid() : null,
            run.getOosBacktestRun() != null ? run.getOosBacktestRun().getExternalUuid() : null,
            run.getWalkForwardRun() != null ? run.getWalkForwardRun().getExternalUuid() : null,
            run.getPaperPortfolio() != null ? run.getPaperPortfolio().getExternalUuid() : null,
            run.getEvidenceStartUtc(),
            run.getEvidenceEndUtc(),
            run.getExpiresAtUtc(),
            run.getSuspendedAtUtc(),
            run.getSuspensionReason(),
            run.getSummaryDetail(),
            run.getCompletedAtUtc(),
            run.getCreatedAtUtc(),
            run.getUpdatedAtUtc(),
            false,
            summary,
            gates,
            failures,
            transitions,
            approvals
        );
    }

    private static QualificationGateResponse toGateResponse(ValidationCheckEntity chk) {
        String status = switch (chk.getCheckOutcome()) {
            case PASS -> "PASS";
            case FAIL -> "FAIL";
            case INCOMPLETE -> "PENDING";
        };
        return new QualificationGateResponse(
            chk.getCheckCode(),
            chk.getCheckName(),
            chk.getGateStage(),
            status,
            chk.getObservedValue(),
            chk.getThresholdValue(),
            chk.getEvidenceSource(),
            chk.getEvaluatedAtUtc() != null ? chk.getEvaluatedAtUtc() : chk.getCreatedAtUtc(),
            chk.getDetail()
        );
    }

    private static ValidationStage deriveValidationStage(QualificationStatus status) {
        return switch (status) {
            case PENDING_PAPER_TRADING, PAPER_TRADING_IN_PROGRESS, PAPER_TRADING_FAILED -> ValidationStage.PAPER_QUALIFICATION;
            case READY_FOR_INDEPENDENT_REVIEW, APPROVED_FOR_DEPLOYMENT_REVIEW, REJECTED, SUSPENDED, EXPIRED -> ValidationStage.PRE_LIVE_REVIEW;
            default -> ValidationStage.QUANT_GATE;
        };
    }

    private static Instant resolveEvidenceStart(BacktestConfigurationEntity isCfg, BacktestConfigurationEntity oosCfg, PaperEvidenceInput paper) {
        Instant min = isCfg != null ? isCfg.getStartDateUtc() : null;
        if (oosCfg != null && oosCfg.getStartDateUtc() != null && (min == null || oosCfg.getStartDateUtc().isBefore(min))) {
            min = oosCfg.getStartDateUtc();
        }
        if (paper != null && paper.firstActivityUtc() != null && (min == null || paper.firstActivityUtc().isBefore(min))) {
            min = paper.firstActivityUtc();
        }
        return min;
    }

    private static Instant resolveEvidenceEnd(BacktestConfigurationEntity isCfg, BacktestConfigurationEntity oosCfg, Instant now) {
        Instant max = isCfg != null ? isCfg.getEndDateUtc() : null;
        if (oosCfg != null && oosCfg.getEndDateUtc() != null && (max == null || oosCfg.getEndDateUtc().isAfter(max))) {
            max = oosCfg.getEndDateUtc();
        }
        return max != null ? max : now;
    }

    private static String resolveCorrelationId(String header) {
        if (header != null && !header.isBlank()) {
            return header.trim().substring(0, Math.min(header.trim().length(), 64));
        }
        String mdc = MDC.get("correlationId");
        if (mdc != null && !mdc.isBlank()) {
            return mdc.trim().substring(0, Math.min(mdc.trim().length(), 64));
        }
        return "val-" + UUID.randomUUID().toString().substring(0, 12);
    }

    private static String normalizeIdempotencyKey(String key) {
        if (key == null || key.isBlank()) {
            return null;
        }
        return truncate(key.trim(), 128);
    }

    private static String truncate(String val, int maxLen) {
        if (val == null) return null;
        return val.length() <= maxLen ? val : val.substring(0, maxLen);
    }

    private static String sha256Hex(String raw) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }
}
