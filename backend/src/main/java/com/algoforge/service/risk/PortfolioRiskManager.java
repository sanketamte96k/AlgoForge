package com.algoforge.service.risk;

import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.exception.DuplicateResourceException;
import com.algoforge.common.exception.ResourceNotFoundException;
import com.algoforge.common.mapping.MappingSupport;
import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.entity.EmergencyStopEventEntity;
import com.algoforge.entity.ExchangeContractSpecEntity;
import com.algoforge.entity.InstrumentEntity;
import com.algoforge.entity.InstrumentRiskLimitEntity;
import com.algoforge.entity.OutboxEventEntity;
import com.algoforge.entity.PortfolioBalanceEntity;
import com.algoforge.entity.PortfolioEntity;
import com.algoforge.entity.PortfolioRiskLimitEntity;
import com.algoforge.entity.RiskConfigurationEntity;
import com.algoforge.entity.RiskEventEntity;
import com.algoforge.entity.RiskProfileEntity;
import com.algoforge.entity.RiskViolationEntity;
import com.algoforge.entity.StrategyRiskLimitEntity;
import com.algoforge.entity.StrategyVersionEntity;
import com.algoforge.enums.AccountScope;
import com.algoforge.enums.AuditActorType;
import com.algoforge.enums.EmergencyStopScope;
import com.algoforge.enums.EmergencyStopTriggerSource;
import com.algoforge.enums.NotificationCategory;
import com.algoforge.enums.OutboxPublishStatus;
import com.algoforge.enums.RiskEventCategory;
import com.algoforge.enums.RiskEventSeverity;
import com.algoforge.enums.SecurityEventOutcome;
import com.algoforge.enums.SecurityEventSeverity;
import com.algoforge.enums.TradeSide;
import com.algoforge.enums.TradingMode;
import com.algoforge.repository.EmergencyStopEventRepository;
import com.algoforge.repository.ExchangeContractSpecRepository;
import com.algoforge.repository.InstrumentRepository;
import com.algoforge.repository.InstrumentRiskLimitRepository;
import com.algoforge.repository.OutboxEventRepository;
import com.algoforge.repository.PortfolioBalanceRepository;
import com.algoforge.repository.PortfolioRepository;
import com.algoforge.repository.PortfolioRiskLimitRepository;
import com.algoforge.repository.RiskConfigurationRepository;
import com.algoforge.repository.RiskEventRepository;
import com.algoforge.repository.RiskProfileRepository;
import com.algoforge.repository.RiskViolationRepository;
import com.algoforge.repository.StrategyRiskLimitRepository;
import com.algoforge.repository.StrategyVersionRepository;
import com.algoforge.service.audit.SecurityAuditService;
import com.algoforge.service.identity.RbacConstants;
import com.algoforge.service.notification.NotificationService;
import com.algoforge.service.notification.dto.NotificationDtos.CreateNotificationCommand;
import com.algoforge.service.risk.EmergencyExecutionControlPort.EmergencyControlDispatchResult;
import com.algoforge.service.risk.PortfolioRiskMetricsCalculator.PortfolioRiskSnapshot;
import com.algoforge.service.risk.dto.RiskDtos.PortfolioRiskStateSummaryResponse;
import com.algoforge.service.risk.dto.RiskDtos.ReleaseRiskReservationRequest;
import com.algoforge.service.risk.dto.RiskDtos.RiskEntryEvaluationRequest;
import com.algoforge.service.risk.dto.RiskDtos.RiskEvaluationDecision;
import com.algoforge.service.risk.dto.RiskDtos.RiskReservationReleaseResponse;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Authoritative central portfolio and strategy risk manager.
 * Enforces daily loss (2% IST), persistent emergency loss locks (3%), snapshot-backed drawdown (8%),
 * risk-per-trade budget (0.5%), margin utilization (30%), single-instrument (40%), BTC+ETH combined (60%),
 * strategy/instrument limits, verified contract spec validation, and concurrent reservation serialization
 * under canonical {@code PESSIMISTIC_WRITE} lock ordering without placing exchange orders.
 */
@Service
public class PortfolioRiskManager {

    private static final long DEFAULT_RESERVATION_TTL_SECONDS = 300L;

    private final PortfolioRepository portfolioRepository;
    private final PortfolioBalanceRepository portfolioBalanceRepository;
    private final StrategyVersionRepository strategyVersionRepository;
    private final InstrumentRepository instrumentRepository;
    private final ExchangeContractSpecRepository contractSpecRepository;
    private final RiskProfileRepository riskProfileRepository;
    private final RiskConfigurationRepository riskConfigurationRepository;
    private final PortfolioRiskLimitRepository portfolioRiskLimitRepository;
    private final StrategyRiskLimitRepository strategyRiskLimitRepository;
    private final InstrumentRiskLimitRepository instrumentRiskLimitRepository;
    private final EmergencyStopEventRepository emergencyStopRepository;
    private final RiskEventRepository riskEventRepository;
    private final RiskViolationRepository riskViolationRepository;
    private final OutboxEventRepository outboxEventRepository;
    private final PortfolioRiskMetricsCalculator metricsCalculator;
    private final EmergencyExecutionControlPort emergencyControlPort;
    private final SecurityAuditService securityAuditService;
    private final NotificationService notificationService;
    private final ObjectMapper objectMapper;
    private final Clock utcClock;

    public PortfolioRiskManager(
        PortfolioRepository portfolioRepository,
        PortfolioBalanceRepository portfolioBalanceRepository,
        StrategyVersionRepository strategyVersionRepository,
        InstrumentRepository instrumentRepository,
        ExchangeContractSpecRepository contractSpecRepository,
        RiskProfileRepository riskProfileRepository,
        RiskConfigurationRepository riskConfigurationRepository,
        PortfolioRiskLimitRepository portfolioRiskLimitRepository,
        StrategyRiskLimitRepository strategyRiskLimitRepository,
        InstrumentRiskLimitRepository instrumentRiskLimitRepository,
        EmergencyStopEventRepository emergencyStopRepository,
        RiskEventRepository riskEventRepository,
        RiskViolationRepository riskViolationRepository,
        OutboxEventRepository outboxEventRepository,
        PortfolioRiskMetricsCalculator metricsCalculator,
        EmergencyExecutionControlPort emergencyControlPort,
        SecurityAuditService securityAuditService,
        NotificationService notificationService,
        ObjectMapper objectMapper,
        Clock utcClock
    ) {
        this.portfolioRepository = portfolioRepository;
        this.portfolioBalanceRepository = portfolioBalanceRepository;
        this.strategyVersionRepository = strategyVersionRepository;
        this.instrumentRepository = instrumentRepository;
        this.contractSpecRepository = contractSpecRepository;
        this.riskProfileRepository = riskProfileRepository;
        this.riskConfigurationRepository = riskConfigurationRepository;
        this.portfolioRiskLimitRepository = portfolioRiskLimitRepository;
        this.strategyRiskLimitRepository = strategyRiskLimitRepository;
        this.instrumentRiskLimitRepository = instrumentRiskLimitRepository;
        this.emergencyStopRepository = emergencyStopRepository;
        this.riskEventRepository = riskEventRepository;
        this.riskViolationRepository = riskViolationRepository;
        this.outboxEventRepository = outboxEventRepository;
        this.metricsCalculator = metricsCalculator;
        this.emergencyControlPort = emergencyControlPort;
        this.securityAuditService = securityAuditService;
        this.notificationService = notificationService;
        this.objectMapper = objectMapper;
        this.utcClock = utcClock;
    }

    @Transactional
    @PreAuthorize("hasAnyAuthority('PAPER_TRADE_EXECUTE','LIVE_EXECUTION_CONTROL')")
    public RiskEvaluationDecision evaluateEntry(
        RiskEntryEvaluationRequest request,
        Long actorUserId,
        Collection<? extends GrantedAuthority> authorities,
        String sourceIp,
        String correlationId
    ) {
        Instant nowUtc = utcClock.instant();
        String corrId = RiskCalculationSupport.resolveCorrelationId(correlationId);

        UUID portfolioUuid = MappingSupport.parseUuid(request.portfolioUuid(), "portfolioUuid");
        UUID strategyVersionUuid = MappingSupport.parseUuid(request.strategyVersionUuid(), "strategyVersionUuid");
        UUID instrumentUuid = MappingSupport.parseUuid(request.instrumentUuid(), "instrumentUuid");

        // Canonical lock order step 1: portfolios (FOR UPDATE)
        PortfolioEntity portfolio = portfolioRepository.findByExternalUuidForUpdate(portfolioUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Portfolio was not found."));
        RiskCalculationSupport.enforceOwner(
            portfolio, actorUserId, "Only the portfolio owner may evaluate entries against this portfolio."
        );
        if (portfolio.getAccountScope() != request.expectedScope()) {
            throw new BusinessRuleViolationException(
                "CROSS_SCOPE_MUTATION_FORBIDDEN",
                "Operation scope " + request.expectedScope() + " does not match portfolio scope "
                    + portfolio.getAccountScope() + "."
            );
        }
        Set<String> perms = extractPermissions(authorities);
        if (portfolio.getAccountScope() == AccountScope.PAPER) {
            if (!perms.contains(RbacConstants.PERM_PAPER_TRADE_EXECUTE)) {
                throw new AccessDeniedException("PAPER risk evaluation requires PAPER_TRADE_EXECUTE.");
            }
        } else if (!perms.contains(RbacConstants.PERM_LIVE_EXECUTION_CONTROL)) {
            throw new AccessDeniedException("LIVE risk evaluation requires LIVE_EXECUTION_CONTROL.");
        }

        if (!Boolean.TRUE.equals(portfolio.getIsActive())) {
            throw new BusinessRuleViolationException("PORTFOLIO_INACTIVE", "Cannot evaluate entries on a disabled portfolio.");
        }

        // Canonical lock order step 2: portfolio_balances (FOR UPDATE)
        portfolioBalanceRepository.findByPortfolioIdAndCurrencyForUpdate(
            portfolio.getId(), portfolio.getReportingCurrency()
        );

        String reservationKey = "risk-res:" + portfolio.getId() + ":" + request.idempotencyKey().trim();
        boolean reserveRequested = Boolean.TRUE.equals(request.reserveRisk());
        if (reserveRequested && outboxEventRepository.findByIdempotencyKeyForUpdate(reservationKey).isPresent()) {
            throw new DuplicateResourceException(
                "DUPLICATE_RISK_RESERVATION",
                "Duplicate risk reservation idempotencyKey '" + request.idempotencyKey().trim() + "'."
            );
        }

        StrategyVersionEntity strategyVersion = strategyVersionRepository.findByExternalUuid(strategyVersionUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Strategy version was not found."));
        InstrumentEntity instrument = instrumentRepository.findByExternalUuid(instrumentUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Instrument was not found."));
        if (!Boolean.TRUE.equals(instrument.getIsSupported())) {
            throw new BusinessRuleViolationException("UNSUPPORTED_INSTRUMENT", "Instrument is not supported for trading.");
        }

        // Resolve active DB risk configuration (never silently replace or invent user config)
        RiskConfigurationEntity config = resolveActiveConfiguration(portfolio, request.profileCode())
            .orElseThrow(() -> new BusinessRuleViolationException(
                "RISK_CONFIGURATION_MISSING",
                "No active risk configuration exists for user and " + portfolio.getAccountScope() + " scope."
            ));
        List<String> discrepancies = DefaultSimulationRiskPolicy.detectDiscrepancies(config);

        // Reconcile expired DAILY_LOSS_AUTO stops ONLY across valid IST midnight when no emergency lock holds
        StopState stopState = evaluateAndReconcileEmergencyStops(portfolio, nowUtc, corrId);

        PortfolioRiskSnapshot snapshot = metricsCalculator.computeSnapshot(
            portfolio, portfolio.getReportingCurrency(), nowUtc
        );

        // Pre-validate contract spec metadata & order precision strictly without inventing multipliers or tick sizes
        ExchangeContractSpecEntity resolvedSpec = resolveContractSpec(request, instrument, portfolio, nowUtc);
        if (resolvedSpec != null) {
            ContractSpecificationValidator.validateOrderPrecision(
                resolvedSpec,
                request.entryPrice(),
                request.stopLossPrice(),
                request.quantity(),
                false
            );
        }
        boolean hasVerifiedSpec = resolvedSpec != null && Boolean.TRUE.equals(resolvedSpec.getSpecVerified());
        boolean allowEstimatedPaper = portfolio.getAccountScope() == AccountScope.PAPER
            && Boolean.TRUE.equals(request.allowUnverifiedPaperEstimate())
            && resolvedSpec != null;

        List<String> reasonCodes = new ArrayList<>();
        List<ViolationSpec> violations = new ArrayList<>();
        RiskEventCategory primaryCategory = RiskEventCategory.PRE_TRADE_REJECTION;
        RiskEventSeverity primarySeverity = RiskEventSeverity.INFO;

        boolean dailyBlockActive = stopState.dailyBlockActive();
        boolean emergencyLockActive = stopState.emergencyLockActive();
        boolean reconciliationRequired = emergencyLockActive;
        int pendingCancelRequestedCount = 0;
        boolean emergencyCloseRequested = false;
        String executionContractStatus = "NONE";

        if (snapshot.currentEquity().compareTo(BigDecimal.ZERO) <= 0) {
            reasonCodes.add("NON_POSITIVE_PORTFOLIO_EQUITY");
            violations.add(new ViolationSpec("NON_POSITIVE_PORTFOLIO_EQUITY", "> 0",
                snapshot.currentEquity().toPlainString(), snapshot.currentEquity().toPlainString()));
        }

        // 1. Emergency-loss threshold (>= 3% initial) or existing emergency stop lock
        if (emergencyLockActive) {
            reasonCodes.add("EMERGENCY_LOCK_ACTIVE");
            primaryCategory = RiskEventCategory.EMERGENCY_DRAWDOWN;
            primarySeverity = RiskEventSeverity.CRITICAL;
            violations.add(new ViolationSpec("EMERGENCY_LOCK_ACTIVE", "UNLOCKED", "LOCKED", "1"));
        } else if (snapshot.dailyLossPct().compareTo(config.getEmergencyLossLimitPct()) >= 0) {
            emergencyLockActive = true;
            dailyBlockActive = true;
            reconciliationRequired = true;
            primaryCategory = RiskEventCategory.EMERGENCY_DRAWDOWN;
            primarySeverity = RiskEventSeverity.CRITICAL;
            reasonCodes.add("EMERGENCY_LOSS_LIMIT_BREACHED");
            BigDecimal delta = snapshot.dailyLossPct().subtract(config.getEmergencyLossLimitPct());
            violations.add(new ViolationSpec(
                "EMERGENCY_LOSS_LIMIT_BREACHED",
                config.getEmergencyLossLimitPct().toPlainString() + "%",
                snapshot.dailyLossPct().toPlainString() + "%",
                delta.toPlainString()
            ));

            RiskEventEntity emgEvent = persistRiskEvent(
                portfolio, config, strategyVersion, RiskEventCategory.EMERGENCY_DRAWDOWN, RiskEventSeverity.CRITICAL,
                "EMERGENCY_LOCK_ACTIVATED_PENDING_CLOSE_REQUESTED", corrId,
                "Daily loss " + snapshot.dailyLossPct() + "% breached emergency threshold "
                    + config.getEmergencyLossLimitPct() + "%.",
                nowUtc, violations
            );
            EmergencyStopEventEntity stop = createAutoStopEvent(
                portfolio, emgEvent, EmergencyStopTriggerSource.EMERGENCY_LOSS_AUTO,
                "Emergency loss limit " + config.getEmergencyLossLimitPct() + "% breached (observed "
                    + snapshot.dailyLossPct() + "%).",
                nowUtc
            );
            EmergencyControlDispatchResult cancelResult = emergencyControlPort.requestPendingEntriesCancellation(
                portfolio, stop, corrId, nowUtc
            );
            EmergencyControlDispatchResult closeResult = emergencyControlPort.requestEmergencyPositionClose(
                portfolio, stop, corrId, nowUtc
            );
            pendingCancelRequestedCount = cancelResult.affectedPendingOrdersCount();
            emergencyCloseRequested = closeResult.reconciliationRequired();
            executionContractStatus = closeResult.statusCode();
            stop.setCancelledOrdersCount(pendingCancelRequestedCount);
            emergencyStopRepository.saveAndFlush(stop);

            securityAuditService.recordSecurityAndAudit(
                portfolio.getUser(), AuditActorType.RISK_ENGINE, null,
                "EMERGENCY_LOSS_LOCK_ACTIVATED", SecurityEventSeverity.CRITICAL, SecurityEventOutcome.BLOCKED,
                "EMERGENCY_STOP", stop.getExternalUuid().toString(),
                "Emergency lock activated; pending cancel count=" + pendingCancelRequestedCount
                    + "; exposure reconciliation required (no simulated/real closes claimed).",
                null,
                Map.of(
                    "portfolioUuid", portfolio.getExternalUuid().toString(),
                    "dailyLossPct", snapshot.dailyLossPct().toPlainString(),
                    "thresholdPct", config.getEmergencyLossLimitPct().toPlainString(),
                    "pendingCancelCount", pendingCancelRequestedCount
                ),
                sourceIp, corrId
            );

            notificationService.createNotification(new CreateNotificationCommand(
                portfolio.getUser().getId(),
                "RISK_KILL_SWITCH",
                NotificationCategory.CRITICAL,
                "RISK",
                null,
                null,
                null,
                Map.of(
                    "portfolioUuid", portfolio.getExternalUuid().toString(),
                    "emergencyStopUuid", stop.getExternalUuid().toString(),
                    "triggerSource", EmergencyStopTriggerSource.EMERGENCY_LOSS_AUTO.name(),
                    "dailyLossPct", snapshot.dailyLossPct().toPlainString(),
                    "thresholdPct", config.getEmergencyLossLimitPct().toPlainString()
                ),
                "risk-kill-switch:" + stop.getExternalUuid(),
                corrId,
                strategyVersion.getExternalUuid(),
                null,
                null,
                null,
                emgEvent.getExternalUuid()
            ));

            return buildRejectedDecision(
                reasonCodes, "Emergency loss threshold breached; emergency lock activated.",
                portfolio, strategyVersion, instrument, config, discrepancies,
                resolvedSpec, hasVerifiedSpec, allowEstimatedPaper,
                dailyBlockActive, true, true,
                pendingCancelRequestedCount, emergencyCloseRequested, executionContractStatus,
                snapshot, RiskCalculationSupport.ZERO_8, RiskCalculationSupport.ZERO_8,
                RiskCalculationSupport.ZERO_8, computeMaxRiskBudget(snapshot.currentEquity(), config),
                RiskCalculationSupport.ZERO_4, RiskCalculationSupport.ZERO_4, RiskCalculationSupport.ZERO_4,
                RiskCalculationSupport.ZERO_4, nowUtc
            );
        }

        // 2. Daily loss entry-stop (>= 2% initial) -> block new entries ONLY, preserve existing positions!
        if (!dailyBlockActive && snapshot.dailyLossPct().compareTo(config.getDailyLossLimitPct()) >= 0) {
            dailyBlockActive = true;
            primaryCategory = RiskEventCategory.DAILY_LOSS_LIMIT;
            primarySeverity = RiskEventSeverity.WARNING;
            reasonCodes.add("DAILY_LOSS_LIMIT_BREACHED");
            BigDecimal delta = snapshot.dailyLossPct().subtract(config.getDailyLossLimitPct());
            violations.add(new ViolationSpec(
                "DAILY_LOSS_LIMIT_BREACHED",
                config.getDailyLossLimitPct().toPlainString() + "%",
                snapshot.dailyLossPct().toPlainString() + "%",
                delta.toPlainString()
            ));
            RiskEventEntity dailyEvent = persistRiskEvent(
                portfolio, config, strategyVersion, RiskEventCategory.DAILY_LOSS_LIMIT, RiskEventSeverity.WARNING,
                "DAILY_ENTRY_BLOCK_ACTIVATED_POSITIONS_PRESERVED", corrId,
                "Daily loss " + snapshot.dailyLossPct() + "% breached daily entry-stop limit "
                    + config.getDailyLossLimitPct() + "% (existing positions preserved).",
                nowUtc, violations
            );
            EmergencyStopEventEntity dailyStop = createAutoStopEvent(
                portfolio, dailyEvent, EmergencyStopTriggerSource.DAILY_LOSS_AUTO,
                "Daily loss entry-stop " + config.getDailyLossLimitPct() + "% reached on IST date "
                    + snapshot.istDate() + "; positions preserved.",
                nowUtc
            );
            EmergencyControlDispatchResult cancelPending = emergencyControlPort.requestPendingEntriesCancellation(
                portfolio, dailyStop, corrId, nowUtc
            );
            pendingCancelRequestedCount = cancelPending.affectedPendingOrdersCount();
            executionContractStatus = cancelPending.statusCode();
            dailyStop.setCancelledOrdersCount(pendingCancelRequestedCount);
            emergencyStopRepository.saveAndFlush(dailyStop);

            securityAuditService.recordSecurityAndAudit(
                portfolio.getUser(), AuditActorType.RISK_ENGINE, null,
                "DAILY_LOSS_ENTRY_BLOCK_ACTIVATED", SecurityEventSeverity.WARNING, SecurityEventOutcome.BLOCKED,
                "EMERGENCY_STOP", dailyStop.getExternalUuid().toString(),
                "Daily loss entry-stop activated for IST day " + snapshot.istDate() + "; existing positions preserved.",
                null,
                Map.of(
                    "portfolioUuid", portfolio.getExternalUuid().toString(),
                    "dailyLossPct", snapshot.dailyLossPct().toPlainString(),
                    "limitPct", config.getDailyLossLimitPct().toPlainString()
                ),
                sourceIp, corrId
            );

            notificationService.createNotification(new CreateNotificationCommand(
                portfolio.getUser().getId(),
                "RISK_LIMIT_BREACH",
                NotificationCategory.WARNING,
                "RISK",
                null,
                null,
                null,
                Map.of(
                    "portfolioUuid", portfolio.getExternalUuid().toString(),
                    "emergencyStopUuid", dailyStop.getExternalUuid().toString(),
                    "ruleCode", "DAILY_LOSS_LIMIT_BREACHED",
                    "dailyLossPct", snapshot.dailyLossPct().toPlainString(),
                    "limitPct", config.getDailyLossLimitPct().toPlainString()
                ),
                "risk-daily-loss:" + dailyEvent.getExternalUuid(),
                corrId,
                strategyVersion.getExternalUuid(),
                null,
                null,
                null,
                dailyEvent.getExternalUuid()
            ));

            return buildRejectedDecision(
                reasonCodes, "Daily loss entry-stop active; existing positions preserved.",
                portfolio, strategyVersion, instrument, config, discrepancies,
                resolvedSpec, hasVerifiedSpec, allowEstimatedPaper,
                true, false, false,
                pendingCancelRequestedCount, false, executionContractStatus,
                snapshot, RiskCalculationSupport.ZERO_8, RiskCalculationSupport.ZERO_8,
                RiskCalculationSupport.ZERO_8, computeMaxRiskBudget(snapshot.currentEquity(), config),
                RiskCalculationSupport.ZERO_4, RiskCalculationSupport.ZERO_4, RiskCalculationSupport.ZERO_4,
                RiskCalculationSupport.ZERO_4, nowUtc
            );
        } else if (dailyBlockActive) {
            reasonCodes.add("DAILY_ENTRY_BLOCK_ACTIVE");
            primaryCategory = RiskEventCategory.DAILY_LOSS_LIMIT;
            primarySeverity = RiskEventSeverity.WARNING;
            violations.add(new ViolationSpec("DAILY_ENTRY_BLOCK_ACTIVE", "UNBLOCKED", "BLOCKED", "1"));
        }

        // 3. Portfolio drawdown check (>= 8% initial)
        if (snapshot.drawdownPct().compareTo(config.getMaxPortfolioDrawdownPct()) >= 0) {
            reasonCodes.add("MAX_PORTFOLIO_DRAWDOWN_BREACHED");
            primaryCategory = RiskEventCategory.EMERGENCY_DRAWDOWN;
            primarySeverity = RiskEventSeverity.CRITICAL;
            violations.add(new ViolationSpec(
                "MAX_PORTFOLIO_DRAWDOWN_BREACHED",
                config.getMaxPortfolioDrawdownPct().toPlainString() + "%",
                snapshot.drawdownPct().toPlainString() + "%",
                snapshot.drawdownPct().subtract(config.getMaxPortfolioDrawdownPct()).toPlainString()
            ));
        }

        // 4. Validate stop-loss distance & contract specification
        if (request.stopLossPrice() == null || request.stopLossPrice().compareTo(BigDecimal.ZERO) <= 0) {
            reasonCodes.add("MISSING_OR_INVALID_STOP_LOSS");
            violations.add(new ViolationSpec("MISSING_OR_INVALID_STOP_LOSS", "> 0",
                String.valueOf(request.stopLossPrice()), null));
        } else if ((request.direction() == TradeSide.LONG && request.stopLossPrice().compareTo(request.entryPrice()) >= 0)
            || (request.direction() == TradeSide.SHORT && request.stopLossPrice().compareTo(request.entryPrice()) <= 0)) {
            reasonCodes.add("INVALID_STOP_LOSS_DIRECTION");
            violations.add(new ViolationSpec(
                "INVALID_STOP_LOSS_DIRECTION",
                request.direction() == TradeSide.LONG ? "< entryPrice" : "> entryPrice",
                request.stopLossPrice().toPlainString(),
                null
            ));
        }

        if (!hasVerifiedSpec && !allowEstimatedPaper) {
            reasonCodes.add("CONTRACT_SPEC_UNVERIFIED");
            if (primarySeverity == RiskEventSeverity.INFO) {
                primarySeverity = RiskEventSeverity.WARNING;
            }
            violations.add(new ViolationSpec(
                "CONTRACT_SPEC_UNVERIFIED",
                "VERIFIED_CONTRACT_SPEC",
                resolvedSpec == null ? "MISSING" : "SPEC_VERIFIED_FALSE",
                null
            ));
        }

        BigDecimal multiplier = resolvedSpec != null ? resolvedSpec.getContractMultiplier() : BigDecimal.ZERO;
        BigDecimal proposedNotional = RiskCalculationSupport.ZERO_8;
        BigDecimal proposedMarginRequired = RiskCalculationSupport.ZERO_8;
        BigDecimal proposedRiskAmount = RiskCalculationSupport.ZERO_8;
        BigDecimal maxRiskBudgetAmount = computeMaxRiskBudget(snapshot.currentEquity(), config);

        if (resolvedSpec != null && snapshot.currentEquity().compareTo(BigDecimal.ZERO) > 0) {
            proposedNotional = request.quantity()
                .multiply(request.entryPrice())
                .multiply(multiplier)
                .setScale(8, RoundingMode.HALF_UP);
            proposedMarginRequired = proposedNotional
                .divide(request.requestedLeverage(), 8, RoundingMode.HALF_UP);

            if (request.stopLossPrice() != null && request.stopLossPrice().compareTo(BigDecimal.ZERO) > 0) {
                BigDecimal stopDistance = request.entryPrice().subtract(request.stopLossPrice()).abs();
                BigDecimal stopLossRisk = request.quantity()
                    .multiply(stopDistance)
                    .multiply(multiplier)
                    .setScale(8, RoundingMode.HALF_UP);
                BigDecimal feeEst = request.estimatedFeeAmount() == null
                    ? RiskCalculationSupport.ZERO_8
                    : MappingSupport.requireScaleAtMost(request.estimatedFeeAmount(), 8, "estimatedFeeAmount");
                BigDecimal slippageBps = request.estimatedSlippageBps() == null
                    ? BigDecimal.ZERO
                    : MappingSupport.requireScaleAtMost(request.estimatedSlippageBps(), 6, "estimatedSlippageBps");
                BigDecimal slippageCost = proposedNotional
                    .multiply(slippageBps)
                    .divide(RiskCalculationSupport.TEN_THOUSAND_BPS, 8, RoundingMode.HALF_UP);
                proposedRiskAmount = stopLossRisk.add(feeEst).add(slippageCost).setScale(8, RoundingMode.HALF_UP);
            }
        }

        BigDecimal currentMarginUtilPct = RiskCalculationSupport.pctOf(
            snapshot.lockedMargin().add(snapshot.activeReservedMargin()),
            snapshot.currentEquity()
        );
        BigDecimal projectedMarginUtilPct = RiskCalculationSupport.pctOf(
            snapshot.lockedMargin().add(snapshot.activeReservedMargin()).add(proposedMarginRequired),
            snapshot.currentEquity()
        );

        BigDecimal existingInstrumentNotional = snapshot.positionNotionalByInstrumentId()
            .getOrDefault(instrument.getId(), RiskCalculationSupport.ZERO_8)
            .add(snapshot.reservedNotionalByInstrumentId().getOrDefault(instrument.getId(), RiskCalculationSupport.ZERO_8));
        BigDecimal projectedSingleInstrumentPct = RiskCalculationSupport.pctOf(
            existingInstrumentNotional.add(proposedNotional),
            snapshot.currentEquity()
        );

        boolean isBtcOrEth = RiskCalculationSupport.isBtcOrEthSymbol(instrument.getSymbol());
        BigDecimal projectedBtcEthCombinedPct = RiskCalculationSupport.pctOf(
            snapshot.btcEthOpenNotional()
                .add(snapshot.activeReservedBtcEthNotional())
                .add(isBtcOrEth ? proposedNotional : RiskCalculationSupport.ZERO_8),
            snapshot.currentEquity()
        );

        if (resolvedSpec != null && reasonCodes.stream().noneMatch(c -> c.startsWith("INVALID_STOP") || c.startsWith("MISSING_OR_INVALID"))) {
            // 5. Leverage & slippage checks
            if (request.requestedLeverage().compareTo(config.getMaxLeverage()) > 0) {
                reasonCodes.add("CONFIG_MAX_LEVERAGE_EXCEEDED");
                violations.add(new ViolationSpec("CONFIG_MAX_LEVERAGE_EXCEEDED",
                    config.getMaxLeverage().toPlainString(), request.requestedLeverage().toPlainString(), null));
            }
            if (request.requestedLeverage().compareTo(resolvedSpec.getMaxExchangeLeverage()) > 0) {
                reasonCodes.add("EXCHANGE_SPEC_MAX_LEVERAGE_EXCEEDED");
                violations.add(new ViolationSpec("EXCHANGE_SPEC_MAX_LEVERAGE_EXCEEDED",
                    resolvedSpec.getMaxExchangeLeverage().toPlainString(), request.requestedLeverage().toPlainString(), null));
            }

            // 6. Risk-per-trade budget check (<= 0.5% initial)
            if (proposedRiskAmount.compareTo(maxRiskBudgetAmount) > 0) {
                reasonCodes.add("RISK_PER_TRADE_BUDGET_EXCEEDED");
                violations.add(new ViolationSpec(
                    "RISK_PER_TRADE_BUDGET_EXCEEDED",
                    maxRiskBudgetAmount.toPlainString(),
                    proposedRiskAmount.toPlainString(),
                    proposedRiskAmount.subtract(maxRiskBudgetAmount).toPlainString()
                ));
            }

            // 7. Margin utilization check (<= 30% initial)
            if (projectedMarginUtilPct.compareTo(config.getMaxMarginUtilizationPct()) > 0) {
                reasonCodes.add("MAX_MARGIN_UTILIZATION_EXCEEDED");
                if (primaryCategory == RiskEventCategory.PRE_TRADE_REJECTION) {
                    primaryCategory = RiskEventCategory.MARGIN_WARNING;
                    primarySeverity = RiskEventSeverity.WARNING;
                }
                violations.add(new ViolationSpec(
                    "MAX_MARGIN_UTILIZATION_EXCEEDED",
                    config.getMaxMarginUtilizationPct().toPlainString() + "%",
                    projectedMarginUtilPct.toPlainString() + "%",
                    projectedMarginUtilPct.subtract(config.getMaxMarginUtilizationPct()).toPlainString()
                ));
            }

            // 8. Instrument limit + single-instrument 40% cap
            Optional<InstrumentRiskLimitEntity> instLimitOpt = instrumentRiskLimitRepository
                .findByRiskConfiguration_IdAndInstrument_Id(config.getId(), instrument.getId());
            BigDecimal singleInstCap = DefaultSimulationRiskPolicy.MAX_SINGLE_INSTRUMENT_ALLOCATION_PCT;
            if (instLimitOpt.isPresent()) {
                InstrumentRiskLimitEntity instLimit = instLimitOpt.get();
                if (instLimit.getMaxInstrumentExposurePct().compareTo(singleInstCap) < 0) {
                    singleInstCap = instLimit.getMaxInstrumentExposurePct();
                }
                if (request.requestedLeverage().compareTo(instLimit.getMaxInstrumentLeverage()) > 0) {
                    reasonCodes.add("INSTRUMENT_MAX_LEVERAGE_EXCEEDED");
                    violations.add(new ViolationSpec("INSTRUMENT_MAX_LEVERAGE_EXCEEDED",
                        instLimit.getMaxInstrumentLeverage().toPlainString(),
                        request.requestedLeverage().toPlainString(), null));
                }
                if (request.estimatedSlippageBps() != null
                    && request.estimatedSlippageBps().compareTo(instLimit.getMaxAllowedSlippageBps()) > 0) {
                    reasonCodes.add("SLIPPAGE_LIMIT_EXCEEDED");
                    violations.add(new ViolationSpec("SLIPPAGE_LIMIT_EXCEEDED",
                        instLimit.getMaxAllowedSlippageBps().toPlainString(),
                        request.estimatedSlippageBps().toPlainString(), null));
                }
            }
            if (projectedSingleInstrumentPct.compareTo(singleInstCap) > 0) {
                reasonCodes.add("SINGLE_INSTRUMENT_CAP_EXCEEDED");
                if (primaryCategory == RiskEventCategory.PRE_TRADE_REJECTION) {
                    primaryCategory = RiskEventCategory.CORRELATION_CAP;
                    primarySeverity = RiskEventSeverity.WARNING;
                }
                violations.add(new ViolationSpec(
                    "SINGLE_INSTRUMENT_CAP_EXCEEDED",
                    singleInstCap.toPlainString() + "%",
                    projectedSingleInstrumentPct.toPlainString() + "%",
                    projectedSingleInstrumentPct.subtract(singleInstCap).toPlainString()
                ));
            }

            // 9. BTC + ETH combined 60% cap
            if (isBtcOrEth
                && projectedBtcEthCombinedPct.compareTo(DefaultSimulationRiskPolicy.MAX_BTC_ETH_COMBINED_ALLOCATION_PCT) > 0) {
                reasonCodes.add("BTC_ETH_COMBINED_CAP_EXCEEDED");
                if (primaryCategory == RiskEventCategory.PRE_TRADE_REJECTION) {
                    primaryCategory = RiskEventCategory.CORRELATION_CAP;
                    primarySeverity = RiskEventSeverity.WARNING;
                }
                violations.add(new ViolationSpec(
                    "BTC_ETH_COMBINED_CAP_EXCEEDED",
                    DefaultSimulationRiskPolicy.MAX_BTC_ETH_COMBINED_ALLOCATION_PCT.toPlainString() + "%",
                    projectedBtcEthCombinedPct.toPlainString() + "%",
                    projectedBtcEthCombinedPct.subtract(DefaultSimulationRiskPolicy.MAX_BTC_ETH_COMBINED_ALLOCATION_PCT).toPlainString()
                ));
            }

            // 10. Portfolio risk limits
            Optional<PortfolioRiskLimitEntity> portLimitOpt = portfolioRiskLimitRepository
                .findByRiskConfiguration_IdAndPortfolio_Id(config.getId(), portfolio.getId());
            if (portLimitOpt.isPresent()) {
                PortfolioRiskLimitEntity pl = portLimitOpt.get();
                int projectedCount = snapshot.openPositionsCount() + snapshot.activeReservationCount() + 1;
                if (projectedCount > pl.getMaxConcurrentPositions()) {
                    reasonCodes.add("PORTFOLIO_MAX_CONCURRENT_POSITIONS_EXCEEDED");
                    violations.add(new ViolationSpec("PORTFOLIO_MAX_CONCURRENT_POSITIONS_EXCEEDED",
                        String.valueOf(pl.getMaxConcurrentPositions()), String.valueOf(projectedCount), null));
                }
                BigDecimal projectedGrossPct = RiskCalculationSupport.pctOf(
                    snapshot.grossNotionalExposure().add(snapshot.activeReservedNotional()).add(proposedNotional),
                    snapshot.currentEquity()
                );
                if (projectedGrossPct.compareTo(pl.getMaxGrossNotionalPct()) > 0) {
                    reasonCodes.add("PORTFOLIO_MAX_GROSS_NOTIONAL_EXCEEDED");
                    violations.add(new ViolationSpec("PORTFOLIO_MAX_GROSS_NOTIONAL_EXCEEDED",
                        pl.getMaxGrossNotionalPct().toPlainString() + "%", projectedGrossPct.toPlainString() + "%", null));
                }
                BigDecimal signedProposed = request.direction() == TradeSide.LONG ? proposedNotional : proposedNotional.negate();
                BigDecimal projectedNetPct = RiskCalculationSupport.pctOf(
                    snapshot.netSignedNotionalExposure().add(signedProposed).abs(),
                    snapshot.currentEquity()
                );
                if (projectedNetPct.compareTo(pl.getMaxNetExposurePct()) > 0) {
                    reasonCodes.add("PORTFOLIO_MAX_NET_EXPOSURE_EXCEEDED");
                    violations.add(new ViolationSpec("PORTFOLIO_MAX_NET_EXPOSURE_EXCEEDED",
                        pl.getMaxNetExposurePct().toPlainString() + "%", projectedNetPct.toPlainString() + "%", null));
                }
            }

            // 11. Per-strategy risk budgets & duplicate cooldown
            Optional<StrategyRiskLimitEntity> stratLimitOpt = strategyRiskLimitRepository
                .findByRiskConfiguration_IdAndStrategyVersion_Id(config.getId(), strategyVersion.getId());
            if (stratLimitOpt.isPresent()) {
                StrategyRiskLimitEntity sl = stratLimitOpt.get();
                if (request.requestedLeverage().compareTo(sl.getMaxStrategyLeverage()) > 0) {
                    reasonCodes.add("STRATEGY_MAX_LEVERAGE_EXCEEDED");
                    violations.add(new ViolationSpec("STRATEGY_MAX_LEVERAGE_EXCEEDED",
                        sl.getMaxStrategyLeverage().toPlainString(), request.requestedLeverage().toPlainString(), null));
                }
                int stratOpenPlusReserved = snapshot.openPositionCountByStrategyVersionId()
                    .getOrDefault(strategyVersion.getId(), 0)
                    + snapshot.reservedCountByStrategyVersionId().getOrDefault(strategyVersion.getId(), 0)
                    + 1;
                if (stratOpenPlusReserved > sl.getMaxOpenTrades()) {
                    reasonCodes.add("STRATEGY_MAX_OPEN_TRADES_EXCEEDED");
                    violations.add(new ViolationSpec("STRATEGY_MAX_OPEN_TRADES_EXCEEDED",
                        String.valueOf(sl.getMaxOpenTrades()), String.valueOf(stratOpenPlusReserved), null));
                }
                BigDecimal existingStratNotional = snapshot.positionNotionalByStrategyVersionId()
                    .getOrDefault(strategyVersion.getId(), RiskCalculationSupport.ZERO_8)
                    .add(snapshot.reservedNotionalByStrategyVersionId().getOrDefault(strategyVersion.getId(), RiskCalculationSupport.ZERO_8));
                BigDecimal projectedStratPct = RiskCalculationSupport.pctOf(
                    existingStratNotional.add(proposedNotional),
                    snapshot.currentEquity()
                );
                if (projectedStratPct.compareTo(sl.getMaxStrategyAllocationPct()) > 0) {
                    reasonCodes.add("STRATEGY_ALLOCATION_BUDGET_EXCEEDED");
                    violations.add(new ViolationSpec("STRATEGY_ALLOCATION_BUDGET_EXCEEDED",
                        sl.getMaxStrategyAllocationPct().toPlainString() + "%",
                        projectedStratPct.toPlainString() + "%",
                        projectedStratPct.subtract(sl.getMaxStrategyAllocationPct()).toPlainString()));
                }
                Instant lastReservedAt = snapshot.latestReservationAtByStrategyInstrument()
                    .get(strategyVersion.getId() + ":" + instrument.getId());
                if (lastReservedAt != null && sl.getDuplicateCooldownSeconds() > 0) {
                    long elapsed = Duration.between(lastReservedAt, nowUtc).getSeconds();
                    if (elapsed < sl.getDuplicateCooldownSeconds()) {
                        reasonCodes.add("DUPLICATE_STRATEGY_COOLDOWN_ACTIVE");
                        primaryCategory = RiskEventCategory.DUPLICATE_GUARD;
                        primarySeverity = RiskEventSeverity.WARNING;
                        violations.add(new ViolationSpec("DUPLICATE_STRATEGY_COOLDOWN_ACTIVE",
                            sl.getDuplicateCooldownSeconds() + "s", elapsed + "s", null));
                    }
                }
            }
        }

        if (!reasonCodes.isEmpty()) {
            RiskEventEntity rejectedEvent = persistRiskEvent(
                portfolio, config, strategyVersion, primaryCategory, primarySeverity,
                "ENTRY_REJECTED", corrId,
                "Pre-trade risk rejected: " + String.join(", ", reasonCodes),
                nowUtc, violations
            );
            securityAuditService.recordSecurityAndAudit(
                portfolio.getUser(), AuditActorType.RISK_ENGINE, null,
                "RISK_ENTRY_REJECTED",
                primarySeverity == RiskEventSeverity.CRITICAL ? SecurityEventSeverity.CRITICAL : SecurityEventSeverity.WARNING,
                SecurityEventOutcome.BLOCKED,
                "PORTFOLIO_RISK", portfolio.getExternalUuid().toString(),
                "Entry rejected for " + instrument.getSymbol() + ": " + String.join(", ", reasonCodes),
                null,
                Map.of(
                    "portfolioUuid", portfolio.getExternalUuid().toString(),
                    "strategyVersionUuid", strategyVersion.getExternalUuid().toString(),
                    "instrument", instrument.getSymbol(),
                    "reasons", reasonCodes
                ),
                sourceIp, corrId
            );
            if (hasPortfolioRiskLimitBreach(reasonCodes)) {
                NotificationCategory limitCategory = primarySeverity == RiskEventSeverity.CRITICAL
                    ? NotificationCategory.CRITICAL
                    : NotificationCategory.WARNING;
                notificationService.createNotification(new CreateNotificationCommand(
                    portfolio.getUser().getId(),
                    "RISK_LIMIT_BREACH",
                    limitCategory,
                    "RISK",
                    null,
                    null,
                    null,
                    Map.of(
                        "portfolioUuid", portfolio.getExternalUuid().toString(),
                        "strategyVersionUuid", strategyVersion.getExternalUuid().toString(),
                        "riskEventUuid", rejectedEvent.getExternalUuid().toString(),
                        "instrument", instrument.getSymbol(),
                        "reasons", reasonCodes
                    ),
                    "risk-limit-breach:" + rejectedEvent.getExternalUuid(),
                    corrId,
                    strategyVersion.getExternalUuid(),
                    null,
                    null,
                    null,
                    rejectedEvent.getExternalUuid()
                ));
            }
            return buildRejectedDecision(
                reasonCodes, "Entry rejected by central portfolio risk manager.",
                portfolio, strategyVersion, instrument, config, discrepancies,
                resolvedSpec, hasVerifiedSpec, allowEstimatedPaper,
                dailyBlockActive, emergencyLockActive, reconciliationRequired,
                pendingCancelRequestedCount, emergencyCloseRequested, executionContractStatus,
                snapshot, proposedNotional, proposedMarginRequired, proposedRiskAmount, maxRiskBudgetAmount,
                currentMarginUtilPct, projectedMarginUtilPct, projectedSingleInstrumentPct,
                projectedBtcEthCombinedPct, nowUtc
            );
        }

        // Allowed decision (atomic reservation in outbox_events when reserveRisk=true)
        Instant expiresAt = reserveRequested
            ? nowUtc.plusSeconds(DEFAULT_RESERVATION_TTL_SECONDS)
            : null;
        if (reserveRequested) {
            persistReservation(
                portfolio, strategyVersion, instrument, request, reservationKey, corrId,
                proposedNotional, proposedMarginRequired, proposedRiskAmount, expiresAt
            );
        }

        String decisionStatus = hasVerifiedSpec ? "ALLOW" : "ESTIMATED_ALLOW_UNVERIFIED_SPEC";
        String riskCalcStatus = hasVerifiedSpec ? "EXCHANGE_SPEC_VERIFIED" : "ESTIMATED_UNVERIFIED_SPEC";

        securityAuditService.recordSecurityAndAudit(
            portfolio.getUser(), AuditActorType.RISK_ENGINE, null,
            reserveRequested ? "RISK_ENTRY_ALLOWED_RESERVED" : "RISK_ENTRY_ALLOWED",
            SecurityEventSeverity.INFO, SecurityEventOutcome.SUCCESS,
            "PORTFOLIO_RISK", portfolio.getExternalUuid().toString(),
            "Entry allowed (" + decisionStatus + ") for " + instrument.getSymbol(),
            null,
            Map.of(
                "portfolioUuid", portfolio.getExternalUuid().toString(),
                "strategyVersionUuid", strategyVersion.getExternalUuid().toString(),
                "instrument", instrument.getSymbol(),
                "proposedRiskAmount", proposedRiskAmount.toPlainString(),
                "reserved", reserveRequested
            ),
            sourceIp, corrId
        );

        return new RiskEvaluationDecision(
            true,
            decisionStatus,
            List.of("RISK_CHECKS_PASSED"),
            hasVerifiedSpec
                ? "Entry permitted within verified portfolio and strategy risk limits."
                : "Entry estimated within simulation paper limits using unverified contract spec.",
            portfolio.getExternalUuid().toString(),
            portfolio.getAccountScope(),
            strategyVersion.getExternalUuid().toString(),
            instrument.getExternalUuid().toString(),
            instrument.getSymbol(),
            config.getExternalUuid().toString(),
            riskCalcStatus,
            hasVerifiedSpec,
            DefaultSimulationRiskPolicy.CORRELATION_CAPABILITY_NOT_IMPLEMENTED,
            DefaultSimulationRiskPolicy.CORRELATION_CAPABILITY_NOTE,
            false,
            false,
            false,
            0,
            false,
            "NONE",
            reserveRequested ? request.idempotencyKey().trim() : null,
            expiresAt,
            snapshot.currentEquity(),
            snapshot.peakEquityReference(),
            snapshot.peakEquitySource(),
            snapshot.drawdownPct(),
            snapshot.dailyNetPnlIst(),
            snapshot.dailyLossPct(),
            currentMarginUtilPct,
            projectedMarginUtilPct,
            proposedNotional,
            proposedMarginRequired,
            proposedRiskAmount,
            maxRiskBudgetAmount,
            projectedSingleInstrumentPct,
            isBtcOrEth ? projectedBtcEthCombinedPct : null,
            discrepancies,
            nowUtc
        );
    }

    @Transactional
    @PreAuthorize("hasAnyAuthority('PAPER_TRADE_EXECUTE','LIVE_EXECUTION_CONTROL')")
    public RiskReservationReleaseResponse releaseReservation(
        ReleaseRiskReservationRequest request,
        Long actorUserId,
        Collection<? extends GrantedAuthority> authorities,
        String sourceIp,
        String correlationId
    ) {
        UUID portfolioUuid = MappingSupport.parseUuid(request.portfolioUuid(), "portfolioUuid");
        PortfolioEntity portfolio = portfolioRepository.findByExternalUuidForUpdate(portfolioUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Portfolio was not found."));
        return releaseReservationWithLockedPortfolio(portfolio, request, actorUserId, authorities, sourceIp, correlationId);
    }

    /**
     * Releases an explicit risk reservation when the caller already holds {@code PRIMARY(id)} lock on
     * {@code lockedPortfolio}, avoiding secondary-index {@code external_uuid FOR UPDATE} lock inversion.
     */
    @Transactional
    @PreAuthorize("hasAnyAuthority('PAPER_TRADE_EXECUTE','LIVE_EXECUTION_CONTROL')")
    public RiskReservationReleaseResponse releaseReservationForLockedPortfolio(
        PortfolioEntity lockedPortfolio,
        ReleaseRiskReservationRequest request,
        Long actorUserId,
        Collection<? extends GrantedAuthority> authorities,
        String sourceIp,
        String correlationId
    ) {
        return releaseReservationWithLockedPortfolio(
            Objects.requireNonNull(lockedPortfolio, "lockedPortfolio must not be null."),
            request, actorUserId, authorities, sourceIp, correlationId
        );
    }

    private RiskReservationReleaseResponse releaseReservationWithLockedPortfolio(
        PortfolioEntity portfolio,
        ReleaseRiskReservationRequest request,
        Long actorUserId,
        Collection<? extends GrantedAuthority> authorities,
        String sourceIp,
        String correlationId
    ) {
        Instant nowUtc = utcClock.instant();
        String corrId = RiskCalculationSupport.resolveCorrelationId(correlationId);
        RiskCalculationSupport.enforceOwner(
            portfolio, actorUserId, "Only the portfolio owner may release risk reservations."
        );
        Set<String> perms = extractPermissions(authorities);
        if (portfolio.getAccountScope() == AccountScope.PAPER
            && !perms.contains(RbacConstants.PERM_PAPER_TRADE_EXECUTE)) {
            throw new AccessDeniedException("Releasing PAPER risk reservations requires PAPER_TRADE_EXECUTE.");
        }
        if (portfolio.getAccountScope() == AccountScope.LIVE
            && !perms.contains(RbacConstants.PERM_LIVE_EXECUTION_CONTROL)) {
            throw new AccessDeniedException("Releasing LIVE risk reservations requires LIVE_EXECUTION_CONTROL.");
        }

        String reservationKey = "risk-res:" + portfolio.getId() + ":" + request.idempotencyKey().trim();
        OutboxEventEntity outbox = outboxEventRepository.findByIdempotencyKeyForUpdate(reservationKey)
            .orElseThrow(() -> new ResourceNotFoundException("Risk reservation was not found."));
        if (!PortfolioRiskMetricsCalculator.AGGREGATE_RISK_RESERVATION.equals(outbox.getAggregateType())
            || !portfolio.getId().equals(outbox.getAggregateId())) {
            throw new BusinessRuleViolationException(
                "INVALID_RESERVATION_TARGET",
                "Reservation does not belong to target portfolio."
            );
        }
        if (outbox.getPublishStatus() != OutboxPublishStatus.PENDING) {
            throw new BusinessRuleViolationException(
                "RESERVATION_ALREADY_RELEASED",
                "Risk reservation has already been transitioned to " + outbox.getPublishStatus() + "."
            );
        }

        outbox.setPublishStatus(OutboxPublishStatus.PUBLISHED);
        outbox.setPublishedAtUtc(nowUtc);
        outboxEventRepository.saveAndFlush(outbox);

        securityAuditService.recordSecurityAndAudit(
            portfolio.getUser(), AuditActorType.RISK_ENGINE, null,
            "RISK_RESERVATION_RELEASED", SecurityEventSeverity.INFO, SecurityEventOutcome.SUCCESS,
            "RISK_RESERVATION", reservationKey,
            "Released risk reservation explicitly: " + request.reason().trim(),
            Map.of("status", "PENDING"),
            Map.of("status", "PUBLISHED", "reason", request.reason().trim()),
            sourceIp, corrId
        );

        return new RiskReservationReleaseResponse(
            portfolio.getExternalUuid().toString(),
            request.idempotencyKey().trim(),
            true,
            nowUtc
        );
    }

    /**
     * Idempotently releases an active PENDING PAPER risk reservation during controlled paper
     * emergency close or risk halt. Permits both the portfolio owner with PAPER_TRADE_EXECUTE
     * and an authorized RISK_OFFICER / ADMIN with KILL_SWITCH_TRIGGER. Strictly rejects LIVE scope
     * and never throws if already released or absent.
     */
    @Transactional
    @PreAuthorize("hasAnyAuthority('KILL_SWITCH_TRIGGER','PAPER_TRADE_EXECUTE')")
    public boolean releasePaperReservationIfActive(
        PortfolioEntity portfolio,
        String orderIdempotencyKey,
        String reason,
        Long actorUserId,
        Collection<? extends GrantedAuthority> authorities,
        String sourceIp,
        String correlationId
    ) {
        if (portfolio == null || orderIdempotencyKey == null || orderIdempotencyKey.isBlank()) {
            return false;
        }
        if (portfolio.getAccountScope() != AccountScope.PAPER) {
            throw new BusinessRuleViolationException(
                "PAPER_SCOPE_REQUIRED",
                "Controlled paper reservation release cannot target LIVE portfolios."
            );
        }
        Set<String> perms = extractPermissions(authorities);
        boolean isOwnerWithExec = actorUserId != null
            && portfolio.getUser().getId().equals(actorUserId)
            && perms.contains(RbacConstants.PERM_PAPER_TRADE_EXECUTE);
        boolean isKillSwitchOfficer = perms.contains(RbacConstants.PERM_KILL_SWITCH_TRIGGER);
        if (!isOwnerWithExec && !isKillSwitchOfficer) {
            throw new AccessDeniedException(
                "Releasing PAPER risk reservation requires portfolio ownership (PAPER_TRADE_EXECUTE) or KILL_SWITCH_TRIGGER."
            );
        }

        String cleanOrderKey = orderIdempotencyKey.trim();
        String reservationKey = "risk-res:" + portfolio.getId() + ":" + cleanOrderKey;
        OutboxEventEntity outbox = outboxEventRepository.findByIdempotencyKeyForUpdate(reservationKey).orElse(null);
        if (outbox == null || outbox.getPublishStatus() != OutboxPublishStatus.PENDING) {
            return false;
        }
        if (!PortfolioRiskMetricsCalculator.AGGREGATE_RISK_RESERVATION.equals(outbox.getAggregateType())
            || !portfolio.getId().equals(outbox.getAggregateId())) {
            throw new BusinessRuleViolationException(
                "INVALID_RESERVATION_TARGET",
                "Reservation does not belong to target portfolio."
            );
        }

        Instant nowUtc = utcClock.instant();
        String corrId = RiskCalculationSupport.resolveCorrelationId(correlationId);
        String cleanReason = reason != null && !reason.isBlank()
            ? RiskCalculationSupport.truncate(reason.trim(), 255)
            : "Controlled paper emergency close";

        outbox.setPublishStatus(OutboxPublishStatus.PUBLISHED);
        outbox.setPublishedAtUtc(nowUtc);
        outboxEventRepository.saveAndFlush(outbox);

        securityAuditService.recordSecurityAndAudit(
            portfolio.getUser(), AuditActorType.RISK_ENGINE, null,
            "RISK_RESERVATION_RELEASED", SecurityEventSeverity.INFO, SecurityEventOutcome.SUCCESS,
            "RISK_RESERVATION", reservationKey,
            "Idempotently released PAPER risk reservation: " + cleanReason,
            Map.of("status", "PENDING"),
            Map.of("status", "PUBLISHED", "reason", cleanReason),
            sourceIp, corrId
        );
        return true;
    }

    /** Authoritative gate for future execution engines so central risk checks cannot be bypassed. */
    @Transactional
    public void assertDecisionPermitsEntry(
        PortfolioEntity portfolio,
        StrategyVersionEntity strategyVersion,
        InstrumentEntity instrument,
        String idempotencyKey
    ) {
        if (portfolio == null || strategyVersion == null || instrument == null || idempotencyKey == null) {
            throw new BusinessRuleViolationException("RISK_GATE_BYPASS_FORBIDDEN", "Execution requires an approved risk decision.");
        }
        String key = "risk-res:" + portfolio.getId() + ":" + idempotencyKey.trim();
        OutboxEventEntity outbox = outboxEventRepository.findByIdempotencyKeyForUpdate(key)
            .orElseThrow(() -> new BusinessRuleViolationException(
                "RISK_RESERVATION_REQUIRED",
                "No central risk reservation found for execution request."
            ));
        if (outbox.getPublishStatus() != OutboxPublishStatus.PENDING) {
            throw new BusinessRuleViolationException(
                "RISK_RESERVATION_INACTIVE",
                "Risk reservation is not active (status=" + outbox.getPublishStatus() + ")."
            );
        }
        try {
            JsonNode root = objectMapper.readTree(outbox.getPayloadJson());
            Instant expiresAt = Instant.parse(root.path("expiresAtUtc").asString());
            if (expiresAt.isBefore(utcClock.instant())) {
                throw new BusinessRuleViolationException("RISK_RESERVATION_EXPIRED", "Risk reservation has expired.");
            }
            if (root.path("strategyVersionId").asLong() != strategyVersion.getId()
                || root.path("instrumentId").asLong() != instrument.getId()) {
                throw new BusinessRuleViolationException(
                    "RISK_RESERVATION_MISMATCH",
                    "Risk reservation does not match target strategy version or instrument."
                );
            }
        } catch (BusinessRuleViolationException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BusinessRuleViolationException("RISK_RESERVATION_CORRUPT", "Invalid risk reservation payload.");
        }
    }

    @Transactional
    @PreAuthorize("hasAuthority('RISK_READ')")
    public PortfolioRiskStateSummaryResponse getPortfolioRiskState(
        UUID portfolioUuid,
        Long actorUserId,
        boolean canAuditRead
    ) {
        Instant nowUtc = utcClock.instant();
        PortfolioEntity portfolio = portfolioRepository.findByExternalUuidForUpdate(portfolioUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Portfolio was not found."));
        RiskCalculationSupport.enforceReadable(
            portfolio, actorUserId, canAuditRead, "You do not have permission to view this portfolio's risk state."
        );
        StopState stopState = evaluateAndReconcileEmergencyStops(portfolio, nowUtc, RiskCalculationSupport.resolveCorrelationId(null));
        PortfolioRiskSnapshot snapshot = metricsCalculator.computeSnapshot(
            portfolio, portfolio.getReportingCurrency(), nowUtc
        );
        Optional<RiskConfigurationEntity> cfgOpt = resolveActiveConfiguration(portfolio, null);
        List<String> discrepancies = cfgOpt.map(DefaultSimulationRiskPolicy::detectDiscrepancies)
            .orElse(List.of("No active risk configuration in database."));

        return new PortfolioRiskStateSummaryResponse(
            portfolio.getExternalUuid().toString(),
            portfolio.getAccountScope(),
            cfgOpt.map(c -> c.getExternalUuid().toString()).orElse(null),
            snapshot.currentEquity(),
            snapshot.peakEquityReference(),
            snapshot.peakEquitySource(),
            snapshot.drawdownPct(),
            snapshot.dailyNetPnlIst(),
            snapshot.dailyLossPct(),
            RiskCalculationSupport.pctOf(
                snapshot.lockedMargin().add(snapshot.activeReservedMargin()),
                snapshot.currentEquity()
            ),
            snapshot.activeReservedMargin(),
            snapshot.activeReservedNotional(),
            snapshot.activeReservationCount(),
            stopState.dailyBlockActive(),
            stopState.emergencyLockActive(),
            DefaultSimulationRiskPolicy.CORRELATION_CAPABILITY_NOT_IMPLEMENTED,
            DefaultSimulationRiskPolicy.CORRELATION_CAPABILITY_NOTE,
            discrepancies,
            nowUtc
        );
    }

    private Optional<RiskConfigurationEntity> resolveActiveConfiguration(PortfolioEntity portfolio, String profileCode) {
        TradingMode mode = portfolio.getAccountScope() == AccountScope.PAPER ? TradingMode.PAPER : TradingMode.LIVE;
        Optional<RiskProfileEntity> profileOpt;
        if (profileCode != null && !profileCode.isBlank()) {
            profileOpt = riskProfileRepository.findByUser_IdAndProfileCodeAndTradingMode(
                portfolio.getUser().getId(), profileCode.trim(), mode
            );
        } else {
            List<RiskProfileEntity> profiles = riskProfileRepository.findByUser_IdAndTradingMode(
                portfolio.getUser().getId(), mode
            );
            profileOpt = profiles.stream()
                .filter(p -> Boolean.TRUE.equals(p.getIsDefault()))
                .findFirst()
                .or(() -> profiles.stream().findFirst());
        }
        return profileOpt.flatMap(
            profile -> riskConfigurationRepository.findTop1ByRiskProfile_IdAndIsActiveTrueOrderByConfigVersionDesc(profile.getId())
        );
    }

    private StopState evaluateAndReconcileEmergencyStops(PortfolioEntity portfolio, Instant nowUtc, String corrId) {
        LocalDate currentIstDate = RiskCalculationSupport.istDateOf(nowUtc);
        boolean hasPersistentEmergencyLock = false;
        boolean hasCurrentDayDailyBlock = false;

        List<EmergencyStopScope> matchingScopes = portfolio.getAccountScope() == AccountScope.PAPER
            ? List.of(EmergencyStopScope.GLOBAL, EmergencyStopScope.PAPER_ONLY)
            : List.of(EmergencyStopScope.GLOBAL, EmergencyStopScope.LIVE_ONLY);

        Slice<EmergencyStopEventEntity> globalStops = emergencyStopRepository
            .findByIsActiveTrueAndScopeInOrderByTriggeredAtUtcDescIdDesc(matchingScopes, PageRequest.of(0, 50));
        List<EmergencyStopEventEntity> portfolioDailyAutoToExpire = new ArrayList<>();

        for (EmergencyStopEventEntity stop : globalStops.getContent()) {
            if (stop.getTriggerSource() == EmergencyStopTriggerSource.DAILY_LOSS_AUTO) {
                if (!RiskCalculationSupport.istDateOf(stop.getTriggeredAtUtc()).isBefore(currentIstDate)) {
                    hasCurrentDayDailyBlock = true;
                } else {
                    portfolioDailyAutoToExpire.add(stop);
                }
            } else {
                hasPersistentEmergencyLock = true;
            }
        }

        Slice<EmergencyStopEventEntity> portStops = emergencyStopRepository
            .findByPortfolio_IdAndIsActiveTrueOrderByTriggeredAtUtcDescIdDesc(portfolio.getId(), PageRequest.of(0, 50));
        for (EmergencyStopEventEntity stop : portStops.getContent()) {
            if (stop.getTriggerSource() == EmergencyStopTriggerSource.DAILY_LOSS_AUTO) {
                LocalDate trigDate = RiskCalculationSupport.istDateOf(stop.getTriggeredAtUtc());
                if (trigDate.isBefore(currentIstDate)) {
                    portfolioDailyAutoToExpire.add(stop);
                } else {
                    hasCurrentDayDailyBlock = true;
                }
            } else {
                // EMERGENCY_LOSS_AUTO, MANUAL_OPERATOR, EXCHANGE_DISCONNECT, ANOMALY_BURST NEVER auto-reset!
                hasPersistentEmergencyLock = true;
            }
        }

        // Daily block resets at next IST trading day ONLY if emergency lock is NOT active
        if (!hasPersistentEmergencyLock && !portfolioDailyAutoToExpire.isEmpty()) {
            for (EmergencyStopEventEntity expired : portfolioDailyAutoToExpire) {
                expired.setIsActive(Boolean.FALSE);
                expired.setResetAtUtc(nowUtc);
                emergencyStopRepository.saveAndFlush(expired);
                securityAuditService.recordSecurityAndAudit(
                    portfolio.getUser(), AuditActorType.RISK_ENGINE, null,
                    "DAILY_LOSS_BLOCK_IST_RESET", SecurityEventSeverity.INFO, SecurityEventOutcome.SUCCESS,
                    "EMERGENCY_STOP", expired.getExternalUuid().toString(),
                    "Daily loss entry-block reset at new IST trading day " + currentIstDate + ".",
                    Map.of("isActive", true),
                    Map.of("isActive", false, "istDate", currentIstDate.toString()),
                    "127.0.0.1", corrId
                );
            }
        }

        return new StopState(hasCurrentDayDailyBlock || hasPersistentEmergencyLock, hasPersistentEmergencyLock);
    }

    private ExchangeContractSpecEntity resolveContractSpec(
        RiskEntryEvaluationRequest request,
        InstrumentEntity instrument,
        PortfolioEntity portfolio,
        Instant nowUtc
    ) {
        if (request.contractSpecUuid() == null || request.contractSpecUuid().isBlank()) {
            return null;
        }
        UUID specUuid = MappingSupport.parseUuid(request.contractSpecUuid(), "contractSpecUuid");
        ExchangeContractSpecEntity spec = contractSpecRepository.findByExternalUuid(specUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Exchange contract spec was not found."));
        ContractSpecificationValidator.validateAuthoritativeMetadata(
            spec,
            instrument,
            portfolio.getReportingCurrency(),
            nowUtc
        );
        return spec;
    }

    private RiskEventEntity persistRiskEvent(
        PortfolioEntity portfolio,
        RiskConfigurationEntity config,
        StrategyVersionEntity strategyVersion,
        RiskEventCategory category,
        RiskEventSeverity severity,
        String actionTaken,
        String correlationId,
        String detail,
        Instant nowUtc,
        List<ViolationSpec> violations
    ) {
        RiskEventEntity event = new RiskEventEntity();
        event.setExternalUuid(UuidV7Generator.generate());
        event.setRiskConfiguration(config);
        event.setPortfolio(portfolio);
        event.setEventCategory(category);
        event.setSeverity(severity);
        event.setActionTaken(RiskCalculationSupport.truncate(actionTaken, 120));
        event.setCorrelationId(RiskCalculationSupport.resolveCorrelationId(correlationId));
        event.setDetail(RiskCalculationSupport.truncate(detail, 500));
        event.setOccurredAtUtc(nowUtc);
        RiskEventEntity savedEvent = riskEventRepository.saveAndFlush(event);

        for (ViolationSpec v : violations) {
            RiskViolationEntity rv = new RiskViolationEntity();
            rv.setRiskEvent(savedEvent);
            rv.setRiskConfiguration(config);
            rv.setStrategyVersion(strategyVersion);
            rv.setRuleCode(RiskCalculationSupport.truncate(v.ruleCode(), 64));
            rv.setConfiguredLimit(RiskCalculationSupport.truncate(v.configuredLimit(), 64));
            rv.setObservedValue(RiskCalculationSupport.truncate(v.observedValue(), 64));
            rv.setBreachDelta(RiskCalculationSupport.truncate(v.breachDelta(), 64));
            riskViolationRepository.saveAndFlush(rv);
        }
        return savedEvent;
    }

    private EmergencyStopEventEntity createAutoStopEvent(
        PortfolioEntity portfolio,
        RiskEventEntity riskEvent,
        EmergencyStopTriggerSource source,
        String reason,
        Instant nowUtc
    ) {
        EmergencyStopEventEntity stop = new EmergencyStopEventEntity();
        stop.setExternalUuid(UuidV7Generator.generate());
        stop.setPortfolio(portfolio);
        stop.setRiskEvent(riskEvent);
        stop.setTriggerSource(source);
        stop.setScope(EmergencyStopScope.PORTFOLIO);
        stop.setIsActive(Boolean.TRUE);
        stop.setCancelledOrdersCount(0);
        stop.setReason(RiskCalculationSupport.truncate(reason, 500));
        stop.setTriggeredAtUtc(nowUtc);
        return emergencyStopRepository.saveAndFlush(stop);
    }

    private void persistReservation(
        PortfolioEntity portfolio,
        StrategyVersionEntity strategyVersion,
        InstrumentEntity instrument,
        RiskEntryEvaluationRequest request,
        String reservationKey,
        String corrId,
        BigDecimal proposedNotional,
        BigDecimal proposedMarginRequired,
        BigDecimal proposedRiskAmount,
        Instant expiresAtUtc
    ) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("portfolioUuid", portfolio.getExternalUuid().toString());
        payload.put("strategyVersionId", strategyVersion.getId());
        payload.put("strategyVersionUuid", strategyVersion.getExternalUuid().toString());
        payload.put("instrumentId", instrument.getId());
        payload.put("instrumentUuid", instrument.getExternalUuid().toString());
        payload.put("instrumentSymbol", instrument.getSymbol());
        payload.put("direction", request.direction().name());
        payload.put("notional", proposedNotional.toPlainString());
        payload.put("marginRequired", proposedMarginRequired.toPlainString());
        payload.put("riskAmount", proposedRiskAmount.toPlainString());
        payload.put("expiresAtUtc", expiresAtUtc.toString());

        OutboxEventEntity outbox = new OutboxEventEntity();
        outbox.setAggregateType(PortfolioRiskMetricsCalculator.AGGREGATE_RISK_RESERVATION);
        outbox.setAggregateId(portfolio.getId());
        outbox.setEventType(PortfolioRiskMetricsCalculator.EVENT_RISK_ENTRY_RESERVED);
        outbox.setIdempotencyKey(RiskCalculationSupport.truncate(reservationKey, 128));
        outbox.setCorrelationId(corrId);
        outbox.setPublishStatus(OutboxPublishStatus.PENDING);
        outbox.setRetryCount((byte) 0);
        try {
            outbox.setPayloadJson(objectMapper.writeValueAsString(payload));
        } catch (JacksonException ex) {
            throw new IllegalStateException("Failed to serialize risk reservation payload.", ex);
        }
        outboxEventRepository.saveAndFlush(outbox);
    }

    private RiskEvaluationDecision buildRejectedDecision(
        List<String> reasonCodes,
        String summary,
        PortfolioEntity portfolio,
        StrategyVersionEntity strategyVersion,
        InstrumentEntity instrument,
        RiskConfigurationEntity config,
        List<String> discrepancies,
        ExchangeContractSpecEntity resolvedSpec,
        boolean hasVerifiedSpec,
        boolean allowEstimatedPaper,
        boolean dailyBlockActive,
        boolean emergencyLockActive,
        boolean reconciliationRequired,
        int pendingCancelRequestedCount,
        boolean emergencyCloseRequested,
        String executionContractStatus,
        PortfolioRiskSnapshot snapshot,
        BigDecimal proposedNotional,
        BigDecimal proposedMarginRequired,
        BigDecimal proposedRiskAmount,
        BigDecimal maxRiskBudgetAmount,
        BigDecimal currentMarginUtilPct,
        BigDecimal projectedMarginUtilPct,
        BigDecimal projectedSingleInstrumentPct,
        BigDecimal projectedBtcEthCombinedPct,
        Instant nowUtc
    ) {
        String riskCalcStatus = resolvedSpec == null
            ? "UNVERIFIED_CONTRACT_SPEC_MISSING"
            : (hasVerifiedSpec
                ? "EXCHANGE_SPEC_VERIFIED"
                : (allowEstimatedPaper ? "ESTIMATED_UNVERIFIED_SPEC" : "UNVERIFIED_CONTRACT_SPEC"));

        return new RiskEvaluationDecision(
            false,
            "REJECT",
            List.copyOf(reasonCodes),
            summary,
            portfolio.getExternalUuid().toString(),
            portfolio.getAccountScope(),
            strategyVersion.getExternalUuid().toString(),
            instrument.getExternalUuid().toString(),
            instrument.getSymbol(),
            config.getExternalUuid().toString(),
            riskCalcStatus,
            hasVerifiedSpec,
            DefaultSimulationRiskPolicy.CORRELATION_CAPABILITY_NOT_IMPLEMENTED,
            DefaultSimulationRiskPolicy.CORRELATION_CAPABILITY_NOTE,
            dailyBlockActive,
            emergencyLockActive,
            reconciliationRequired,
            pendingCancelRequestedCount,
            emergencyCloseRequested,
            executionContractStatus,
            null,
            null,
            snapshot.currentEquity(),
            snapshot.peakEquityReference(),
            snapshot.peakEquitySource(),
            snapshot.drawdownPct(),
            snapshot.dailyNetPnlIst(),
            snapshot.dailyLossPct(),
            currentMarginUtilPct,
            projectedMarginUtilPct,
            proposedNotional,
            proposedMarginRequired,
            proposedRiskAmount,
            maxRiskBudgetAmount,
            projectedSingleInstrumentPct,
            projectedBtcEthCombinedPct,
            discrepancies,
            nowUtc
        );
    }

    private static BigDecimal computeMaxRiskBudget(BigDecimal equity, RiskConfigurationEntity config) {
        if (equity == null || equity.compareTo(BigDecimal.ZERO) <= 0) {
            return RiskCalculationSupport.ZERO_8;
        }
        return equity.multiply(config.getRiskPerTradePct())
            .divide(RiskCalculationSupport.ONE_HUNDRED, 8, RoundingMode.HALF_UP);
    }

    private static Set<String> extractPermissions(Collection<? extends GrantedAuthority> authorities) {
        if (authorities == null) {
            return Set.of();
        }
        return authorities.stream().map(GrantedAuthority::getAuthority).collect(Collectors.toSet());
    }

    private static boolean hasPortfolioRiskLimitBreach(List<String> reasonCodes) {
        if (reasonCodes == null || reasonCodes.isEmpty()) {
            return false;
        }
        for (String code : reasonCodes) {
            if (code.endsWith("_EXCEEDED")
                || code.endsWith("_BREACHED")
                || code.endsWith("_LOCK_ACTIVE")
                || code.endsWith("_BLOCK_ACTIVE")
                || code.endsWith("_COOLDOWN_ACTIVE")
                || "NON_POSITIVE_PORTFOLIO_EQUITY".equals(code)) {
                return true;
            }
        }
        return false;
    }

    private record StopState(boolean dailyBlockActive, boolean emergencyLockActive) {
    }

    private record ViolationSpec(String ruleCode, String configuredLimit, String observedValue, String breachDelta) {
    }
}
