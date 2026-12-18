package com.algoforge.service.execution.paper;

import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.exception.ResourceNotFoundException;
import com.algoforge.common.mapping.MappingSupport;
import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.entity.EmergencyStopEventEntity;
import com.algoforge.entity.PaperEmergencyCloseExecutionEntity;
import com.algoforge.entity.PaperOrderEntity;
import com.algoforge.entity.PaperOrderFillEntity;
import com.algoforge.entity.PaperPortfolioRiskWatermarkEntity;
import com.algoforge.entity.PaperPortfolioSnapshotEntity;
import com.algoforge.entity.PaperPositionEntity;
import com.algoforge.entity.PaperTradingSessionEntity;
import com.algoforge.entity.PortfolioBalanceEntity;
import com.algoforge.entity.PortfolioEntity;
import com.algoforge.entity.RiskConfigurationEntity;
import com.algoforge.entity.UserEntity;
import com.algoforge.enums.AccountScope;
import com.algoforge.enums.AuditActorType;
import com.algoforge.enums.EmergencyStopScope;
import com.algoforge.enums.EmergencyStopTriggerSource;
import com.algoforge.enums.OperationalAlertSeverity;
import com.algoforge.enums.OrderIntent;
import com.algoforge.enums.OrderStatus;
import com.algoforge.enums.OrderType;
import com.algoforge.enums.PaperEmergencyCloseStatus;
import com.algoforge.enums.PaperSessionStatus;
import com.algoforge.enums.PositionStatus;
import com.algoforge.enums.SecurityEventOutcome;
import com.algoforge.enums.SecurityEventSeverity;
import com.algoforge.enums.TradeSide;
import com.algoforge.repository.EmergencyStopEventRepository;
import com.algoforge.repository.PaperEmergencyCloseExecutionRepository;
import com.algoforge.repository.PaperOrderFillRepository;
import com.algoforge.repository.PaperOrderRepository;
import com.algoforge.repository.PaperPortfolioRiskWatermarkRepository;
import com.algoforge.repository.PaperPortfolioSnapshotRepository;
import com.algoforge.repository.PaperPositionRepository;
import com.algoforge.repository.PaperTradingSessionRepository;
import com.algoforge.repository.PortfolioBalanceRepository;
import com.algoforge.repository.PortfolioRepository;
import com.algoforge.repository.UserRepository;
import com.algoforge.service.audit.SecurityAuditService;
import com.algoforge.service.execution.paper.dto.PaperOperationsDtos.PaperEmergencyCloseResponse;
import com.algoforge.service.execution.paper.dto.PaperOperationsDtos.PaperPortfolioRiskSummaryResponse;
import com.algoforge.service.execution.paper.dto.PaperOperationsDtos.PaperStrategyRiskSummaryItem;
import com.algoforge.service.execution.paper.dto.PaperOperationsDtos.TriggerPaperEmergencyCloseRequest;
import com.algoforge.service.portfolio.DailyPnlService;
import com.algoforge.service.risk.PortfolioRiskManager;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.hibernate.Hibernate;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/**
 * Workstream D: Portfolio and per-strategy risk monitoring (equity, drawdown, exposure, margin,
 * hybrid 2% daily loss entry stop + 3% hard emergency loss trigger) and controlled simulated
 * emergency close scoped exclusively to PAPER portfolios.
 */
@Service
public class PaperOperationalRiskService {

    private static final ZoneId IST_ZONE = ZoneId.of("Asia/Kolkata");
    private static final int MAX_TRANSIENT_LOCK_RETRIES = 3;
    private static final BigDecimal ONE_HUNDRED = new BigDecimal("100");
    private static final BigDecimal DEFAULT_DAILY_LOSS_PCT = new BigDecimal("2.0000");
    private static final BigDecimal DEFAULT_EMERGENCY_LOSS_PCT = new BigDecimal("3.0000");
    private static final BigDecimal DEFAULT_MAX_DRAWDOWN_PCT = new BigDecimal("8.0000");
    private static final BigDecimal DEFAULT_MAX_MARGIN_PCT = new BigDecimal("30.0000");

    private final PortfolioRepository portfolioRepository;
    private final PortfolioBalanceRepository balanceRepository;
    private final PaperTradingSessionRepository sessionRepository;
    private final PaperPositionRepository paperPositionRepository;
    private final PaperOrderRepository paperOrderRepository;
    private final PaperOrderFillRepository fillRepository;
    private final PaperPortfolioSnapshotRepository snapshotRepository;
    private final PaperPortfolioRiskWatermarkRepository watermarkRepository;
    private final EmergencyStopEventRepository emergencyStopRepository;
    private final PaperEmergencyCloseExecutionRepository emergencyCloseExecutionRepository;
    private final UserRepository userRepository;
    private final DailyPnlService dailyPnlService;
    private final PaperPositionService paperPositionService;
    private final PaperMarketDataHealthService marketDataHealthService;
    private final PortfolioRiskManager portfolioRiskManager;
    private final PaperOperationalNotificationService notificationService;
    private final PaperEvidenceCollectionService evidenceService;
    private final SecurityAuditService securityAuditService;
    private final TransactionTemplate requiresNewTxTemplate;
    private final ObjectMapper objectMapper;
    private final Clock utcClock;

    public PaperOperationalRiskService(
        PortfolioRepository portfolioRepository,
        PortfolioBalanceRepository balanceRepository,
        PaperTradingSessionRepository sessionRepository,
        PaperPositionRepository paperPositionRepository,
        PaperOrderRepository paperOrderRepository,
        PaperOrderFillRepository fillRepository,
        PaperPortfolioSnapshotRepository snapshotRepository,
        PaperPortfolioRiskWatermarkRepository watermarkRepository,
        EmergencyStopEventRepository emergencyStopRepository,
        PaperEmergencyCloseExecutionRepository emergencyCloseExecutionRepository,
        UserRepository userRepository,
        DailyPnlService dailyPnlService,
        PaperPositionService paperPositionService,
        PaperMarketDataHealthService marketDataHealthService,
        PortfolioRiskManager portfolioRiskManager,
        PaperOperationalNotificationService notificationService,
        PaperEvidenceCollectionService evidenceService,
        SecurityAuditService securityAuditService,
        PlatformTransactionManager transactionManager,
        ObjectMapper objectMapper,
        Clock utcClock
    ) {
        this.portfolioRepository = portfolioRepository;
        this.balanceRepository = balanceRepository;
        this.sessionRepository = sessionRepository;
        this.paperPositionRepository = paperPositionRepository;
        this.paperOrderRepository = paperOrderRepository;
        this.fillRepository = fillRepository;
        this.snapshotRepository = snapshotRepository;
        this.watermarkRepository = watermarkRepository;
        this.emergencyStopRepository = emergencyStopRepository;
        this.emergencyCloseExecutionRepository = emergencyCloseExecutionRepository;
        this.userRepository = userRepository;
        this.dailyPnlService = dailyPnlService;
        this.paperPositionService = paperPositionService;
        this.marketDataHealthService = marketDataHealthService;
        this.portfolioRiskManager = portfolioRiskManager;
        this.notificationService = notificationService;
        this.evidenceService = evidenceService;
        this.securityAuditService = securityAuditService;
        this.requiresNewTxTemplate = new TransactionTemplate(transactionManager);
        this.requiresNewTxTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.objectMapper = objectMapper;
        this.utcClock = utcClock;
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAnyAuthority('PAPER_READ','RISK_READ')")
    public PaperPortfolioRiskSummaryResponse computeRiskSummary(
        UUID portfolioUuid,
        String rawCurrency,
        Long actorUserId,
        boolean canAuditRead
    ) {
        PortfolioEntity portfolio = portfolioRepository.findByExternalUuid(portfolioUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Paper portfolio was not found."));
        if (portfolio.getAccountScope() != AccountScope.PAPER) {
            throw new BusinessRuleViolationException("PAPER_SCOPE_REQUIRED", "Paper risk monitor requires a PAPER portfolio.");
        }
        PaperTradingSupport.enforcePortfolioReadable(
            portfolio, actorUserId, canAuditRead, "You do not have permission to view paper portfolio risk."
        );

        String currency = PaperTradingSupport.resolveCurrency(rawCurrency, portfolio);
        Instant nowUtc = utcClock.instant();
        LocalDate todayIst = LocalDate.ofInstant(nowUtc, IST_ZONE);

        PortfolioBalanceEntity balance = balanceRepository.findByPortfolio_IdAndCurrency(portfolio.getId(), currency)
            .orElse(null);
        BigDecimal currentEquity = balance != null ? balance.getTotalEquityCurrency() : PaperTradingSupport.ZERO_8;
        BigDecimal lockedMargin = balance != null ? balance.getLockedMargin() : PaperTradingSupport.ZERO_8;

        // Compute cumulative high-water mark & max drawdown from durable watermark + all newer snapshots
        // in chronological order (no 200-snapshot cap truncation).
        PaperPortfolioRiskWatermarkEntity watermark = watermarkRepository
            .findByPortfolio_IdAndCurrency(portfolio.getId(), currency)
            .orElse(null);
        BigDecimal peakEquity = watermark != null
            ? watermark.getPeakEquity().max(currentEquity)
            : currentEquity;
        BigDecimal maxHistoricalDrawdownPct = watermark != null
            ? watermark.getMaxDrawdownPct()
            : BigDecimal.ZERO.setScale(4, RoundingMode.UNNECESSARY);

        Instant cursorTs = watermark != null ? watermark.getLastSnapshotAtUtc() : null;
        Long cursorId = watermark != null ? watermark.getLastSnapshotId() : null;
        Slice<PaperPortfolioSnapshotEntity> slice = (cursorTs != null && cursorId != null)
            ? snapshotRepository.findSliceAfterCursor(
                portfolio.getId(), cursorTs, cursorId, PageRequest.of(0, PaperTradingSupport.STREAM_BATCH)
            )
            : snapshotRepository.findByPortfolio_IdOrderByCapturedAtUtcAscIdAsc(
                portfolio.getId(), PageRequest.of(0, PaperTradingSupport.STREAM_BATCH)
            );
        while (true) {
            Instant lastSeenTs = null;
            Long lastSeenId = null;
            for (PaperPortfolioSnapshotEntity snap : slice.getContent()) {
                lastSeenTs = snap.getCapturedAtUtc();
                lastSeenId = snap.getId();
                if (!currency.equalsIgnoreCase(snap.getReportingCurrency())) {
                    continue;
                }
                BigDecimal eq = snap.getVirtualEquity();
                if (eq.compareTo(peakEquity) > 0) {
                    peakEquity = eq;
                }
                if (peakEquity.compareTo(BigDecimal.ZERO) > 0 && eq.compareTo(peakEquity) < 0) {
                    BigDecimal dd = peakEquity.subtract(eq)
                        .multiply(ONE_HUNDRED)
                        .divide(peakEquity, 4, RoundingMode.HALF_UP);
                    if (dd.compareTo(maxHistoricalDrawdownPct) > 0) {
                        maxHistoricalDrawdownPct = dd;
                    }
                }
            }
            if (!slice.hasNext() || lastSeenTs == null || lastSeenId == null) {
                break;
            }
            slice = snapshotRepository.findSliceAfterCursor(
                portfolio.getId(), lastSeenTs, lastSeenId, PageRequest.of(0, PaperTradingSupport.STREAM_BATCH)
            );
        }

        BigDecimal currentDrawdownPct = BigDecimal.ZERO.setScale(4, RoundingMode.UNNECESSARY);
        if (peakEquity.compareTo(BigDecimal.ZERO) > 0 && currentEquity.compareTo(peakEquity) < 0) {
            currentDrawdownPct = peakEquity.subtract(currentEquity)
                .multiply(ONE_HUNDRED)
                .divide(peakEquity, 4, RoundingMode.HALF_UP);
            if (currentDrawdownPct.compareTo(maxHistoricalDrawdownPct) > 0) {
                maxHistoricalDrawdownPct = currentDrawdownPct;
            }
        }

        // Resolve thresholds from active sessions' RiskConfigurationEntity or defaults
        RiskThresholds thresholds = resolveThresholds(portfolio.getId());

        BigDecimal istDailyNetPnl = dailyPnlService.computeDailyPnl(
            portfolioUuid, todayIst, currency, actorUserId, canAuditRead
        ).dailyNetPnl();
        BigDecimal dailyLossPct = BigDecimal.ZERO.setScale(4, RoundingMode.UNNECESSARY);
        BigDecimal baselineEquity = currentEquity.subtract(istDailyNetPnl);
        if (baselineEquity.compareTo(BigDecimal.ZERO) <= 0) {
            baselineEquity = peakEquity;
        }
        if (baselineEquity.compareTo(BigDecimal.ZERO) > 0 && istDailyNetPnl.compareTo(BigDecimal.ZERO) < 0) {
            dailyLossPct = istDailyNetPnl.abs()
                .multiply(ONE_HUNDRED)
                .divide(baselineEquity, 4, RoundingMode.HALF_UP);
        }

        BigDecimal marginUtilPct = currentEquity.compareTo(BigDecimal.ZERO) > 0
            ? lockedMargin.multiply(ONE_HUNDRED).divide(currentEquity, 4, RoundingMode.HALF_UP)
            : BigDecimal.ZERO.setScale(4, RoundingMode.UNNECESSARY);

        // Exposure by instrument and strategy-level performance breakdown
        Map<String, BigDecimal> exposureByInstrument = new LinkedHashMap<>();
        Map<String, StrategyAccumulator> strategyAcc = new LinkedHashMap<>();

        int sessPage = 0;
        while (true) {
            Page<PaperTradingSessionEntity> sessSlice = sessionRepository.findByPortfolio_IdOrderByCreatedAtUtcDescIdDesc(
                portfolio.getId(), PageRequest.of(sessPage++, PaperTradingSupport.STREAM_BATCH)
            );
            for (PaperTradingSessionEntity s : sessSlice.getContent()) {
                Hibernate.initialize(s.getStrategyVersion());
                Hibernate.initialize(s.getStrategyVersion().getStrategy());
                String svUuid = s.getStrategyVersion().getExternalUuid().toString();
                strategyAcc.computeIfAbsent(svUuid, k -> new StrategyAccumulator(
                    s.getStrategyVersion().getStrategy().getExternalUuid().toString(),
                    s.getStrategyVersion().getStrategy().getName(),
                    svUuid,
                    s.getStrategyVersion().getVersionSemver(),
                    s.getSessionStatus()
                ));
            }
            if (!sessSlice.hasNext()) {
                break;
            }
        }

        int posPage = 0;
        while (true) {
            Page<PaperPositionEntity> posSlice = paperPositionRepository.findByPortfolio_IdOrderByOpenedAtUtcDescIdDesc(
                portfolio.getId(), PageRequest.of(posPage++, PaperTradingSupport.STREAM_BATCH)
            );
            for (PaperPositionEntity p : posSlice.getContent()) {
                Hibernate.initialize(p.getStrategyVersion());
                Hibernate.initialize(p.getStrategyVersion().getStrategy());
                Hibernate.initialize(p.getInstrument());
                String svUuid = p.getStrategyVersion().getExternalUuid().toString();
                StrategyAccumulator acc = strategyAcc.computeIfAbsent(svUuid, k -> new StrategyAccumulator(
                    p.getStrategyVersion().getStrategy().getExternalUuid().toString(),
                    p.getStrategyVersion().getStrategy().getName(),
                    svUuid,
                    p.getStrategyVersion().getVersionSemver(),
                    PaperSessionStatus.STOPPED
                ));

                if (p.getStatus() == PositionStatus.OPEN) {
                    acc.openPositions++;
                    BigDecimal mark = p.getMarkPrice() != null ? p.getMarkPrice() : p.getEntryPrice();
                    BigDecimal notional = p.getQuantity().multiply(mark).setScale(8, RoundingMode.HALF_UP);
                    acc.grossExposure = acc.grossExposure.add(notional);
                    exposureByInstrument.merge(p.getInstrument().getSymbol(), notional, BigDecimal::add);
                }
                BigDecimal realizedNet = p.getRealizedGrossPnl()
                    .subtract(p.getPostedFees())
                    .add(p.getPostedFundingSigned())
                    .setScale(8, RoundingMode.HALF_UP);
                acc.realizedNet = acc.realizedNet.add(realizedNet);
                acc.unrealizedGross = acc.unrealizedGross.add(p.getUnrealizedGrossPnl());
                acc.netCumulative = acc.netCumulative.add(p.getNetPnlCumulative());
            }
            if (!posSlice.hasNext()) {
                break;
            }
        }

        boolean activeEmergencyStop = emergencyStopRepository
            .findByPortfolio_IdAndIsActiveTrueOrderByTriggeredAtUtcDescIdDesc(portfolio.getId(), PageRequest.of(0, 1))
            .hasContent()
            || emergencyStopRepository
                .findByIsActiveTrueAndScopeInOrderByTriggeredAtUtcDescIdDesc(
                    List.of(EmergencyStopScope.GLOBAL, EmergencyStopScope.PAPER_ONLY),
                    PageRequest.of(0, 1)
                ).hasContent();

        boolean dailyLimitHit = dailyLossPct.compareTo(thresholds.dailyLossPct) >= 0;
        boolean emergencyLimitHit = dailyLossPct.compareTo(thresholds.emergencyLossPct) >= 0;

        List<PaperStrategyRiskSummaryItem> breakdown = strategyAcc.values().stream()
            .map(StrategyAccumulator::toItem)
            .toList();

        return new PaperPortfolioRiskSummaryResponse(
            portfolio.getExternalUuid().toString(),
            currency,
            currentEquity,
            peakEquity,
            currentDrawdownPct,
            maxHistoricalDrawdownPct,
            istDailyNetPnl,
            dailyLossPct,
            thresholds.dailyLossPct,
            thresholds.emergencyLossPct,
            thresholds.maxDrawdownPct,
            marginUtilPct,
            thresholds.maxMarginPct,
            dailyLimitHit,
            emergencyLimitHit,
            activeEmergencyStop,
            exposureByInstrument,
            breakdown,
            nowUtc
        );
    }

    /**
     * Controlled simulated emergency close strictly scoped to PAPER portfolios.
     * Enumerates ALL pending orders and ALL OPEN positions across paginated batches without truncation,
     * cancels pending orders and idempotently releases active {@code RISK_RESERVATION} outbox locks,
     * isolates per-item failures cleanly so partial completion + active {@link EmergencyStopEventEntity}
     * lock survive for safe idempotent retry, and records immutable evidence and IN_APP/WebSocket alerts.
     * NEVER touches LIVE scope or exchange APIs.
     */
    @PreAuthorize("hasAnyAuthority('KILL_SWITCH_TRIGGER','PAPER_TRADE_EXECUTE')")
    public PaperEmergencyCloseResponse executeControlledPaperEmergencyClose(
        TriggerPaperEmergencyCloseRequest request,
        Long actorUserId,
        Collection<? extends GrantedAuthority> authorities,
        String sourceIp,
        String correlationId
    ) {
        Instant nowUtc = utcClock.instant();
        String corrId = PaperTradingSupport.resolveCorrelationId(correlationId);
        UUID portfolioUuid = MappingSupport.parseUuid(request.portfolioUuid(), "portfolioUuid");
        String cleanReason = request.reason().trim();

        record InitialEmergencyContext(
            Long portfolioId,
            Long ownerUserId,
            String portfolioUuidStr,
            Long stopEventId,
            String stopEventUuidStr,
            Long executionId,
            String executionUuidStr,
            int haltedSessions
        ) {}

        // Phase 1 (REQUIRES_NEW): Authorize, engage/preserve active PAPER EmergencyStop lock,
        // halt active/paused sessions across all pages, and persist IN_PROGRESS execution tracker.
        InitialEmergencyContext ctx = requiresNewTxTemplate.execute(status -> {
            PortfolioEntity portfolio = portfolioRepository.findByExternalUuidForUpdate(portfolioUuid)
                .orElseThrow(() -> new ResourceNotFoundException("Paper portfolio was not found."));
            if (portfolio.getAccountScope() != AccountScope.PAPER) {
                throw new BusinessRuleViolationException(
                    "PAPER_SCOPE_REQUIRED",
                    "Controlled paper emergency close cannot target a LIVE portfolio."
                );
            }
            UserEntity actor = userRepository.findById(actorUserId)
                .orElseThrow(() -> new ResourceNotFoundException("User account was not found."));
            if (!portfolio.getUser().getId().equals(actorUserId)
                && !hasAuthority(authorities, "KILL_SWITCH_TRIGGER")) {
                throw new BusinessRuleViolationException(
                    "EMERGENCY_CLOSE_UNAUTHORIZED",
                    "Only portfolio owner or RISK_OFFICER/ADMIN with KILL_SWITCH_TRIGGER may trigger paper emergency close."
                );
            }

            EmergencyStopEventEntity activeStop = emergencyStopRepository
                .findByPortfolio_IdAndIsActiveTrueOrderByTriggeredAtUtcDescIdDesc(portfolio.getId(), PageRequest.of(0, 1))
                .getContent()
                .stream()
                .findFirst()
                .orElseGet(() -> {
                    EmergencyStopEventEntity stopEvent = new EmergencyStopEventEntity();
                    stopEvent.setExternalUuid(UuidV7Generator.generate());
                    stopEvent.setTriggeredByUser(actor);
                    stopEvent.setPortfolio(portfolio);
                    stopEvent.setTriggerSource(EmergencyStopTriggerSource.EMERGENCY_LOSS_AUTO);
                    stopEvent.setScope(EmergencyStopScope.PORTFOLIO);
                    stopEvent.setIsActive(Boolean.TRUE);
                    stopEvent.setCancelledOrdersCount(0);
                    stopEvent.setReason(PaperTradingSupport.truncate("Controlled Paper Emergency Close: " + cleanReason, 500));
                    stopEvent.setTriggeredAtUtc(nowUtc);
                    return emergencyStopRepository.saveAndFlush(stopEvent);
                });

            int haltedSessions = 0;
            int sessPage = 0;
            while (true) {
                Page<PaperTradingSessionEntity> sessions = sessionRepository.findByPortfolio_IdOrderByCreatedAtUtcDescIdDesc(
                    portfolio.getId(), PageRequest.of(sessPage++, PaperTradingSupport.STREAM_BATCH)
                );
                for (PaperTradingSessionEntity s : sessions.getContent()) {
                    if (s.getSessionStatus() == PaperSessionStatus.RUNNING || s.getSessionStatus() == PaperSessionStatus.PAUSED) {
                        s.setSessionStatus(PaperSessionStatus.HALTED_BY_RISK);
                        s.setHaltReason(PaperTradingSupport.truncate("Controlled Emergency Close: " + cleanReason, 500));
                        sessionRepository.save(s);
                        haltedSessions++;
                    }
                }
                if (!sessions.hasNext()) {
                    break;
                }
            }

            PaperEmergencyCloseExecutionEntity exec = new PaperEmergencyCloseExecutionEntity();
            exec.setExternalUuid(UuidV7Generator.generate());
            exec.setPortfolio(portfolio);
            exec.setEmergencyStopEvent(activeStop);
            exec.setExecutionStatus(PaperEmergencyCloseStatus.IN_PROGRESS);
            exec.setHaltedSessionsCount(haltedSessions);
            exec.setCorrelationId(corrId);
            exec.setStartedAtUtc(nowUtc);
            exec.setUpdatedAtUtc(nowUtc);
            PaperEmergencyCloseExecutionEntity savedExec = emergencyCloseExecutionRepository.saveAndFlush(exec);

            return new InitialEmergencyContext(
                portfolio.getId(),
                portfolio.getUser().getId(),
                portfolio.getExternalUuid().toString(),
                activeStop.getId(),
                activeStop.getExternalUuid().toString(),
                savedExec.getId(),
                savedExec.getExternalUuid().toString(),
                haltedSessions
            );
        });

        AtomicInteger cancelledCount = new AtomicInteger(0);
        AtomicInteger releasedReservationsCount = new AtomicInteger(0);
        AtomicInteger closedPositions = new AtomicInteger(0);
        AtomicInteger failedOperations = new AtomicInteger(0);
        AtomicInteger transientLockRetries = new AtomicInteger(0);
        List<String> failureDetails = new ArrayList<>();

        // Phase 2: Paginate ALL pending/open orders via ascending ID cursor (zero 100-cap truncation)
        long afterOrderId = 0L;
        while (true) {
            Long batchAfterId = afterOrderId;
            List<Long> orderIdsBatch = requiresNewTxTemplate.execute(st -> {
                Slice<PaperOrderEntity> slice = paperOrderRepository
                    .findByPaperTradingSession_Portfolio_IdAndStatusInAndIdGreaterThanOrderByIdAsc(
                        ctx.portfolioId(),
                        PaperTradingSupport.OPEN_ORDER_STATUSES,
                        batchAfterId,
                        PageRequest.of(0, 100)
                    );
                return slice.getContent().stream().map(PaperOrderEntity::getId).toList();
            });
            if (orderIdsBatch == null || orderIdsBatch.isEmpty()) {
                break;
            }
            for (Long ordId : orderIdsBatch) {
                afterOrderId = Math.max(afterOrderId, ordId);
                try {
                    executeWithTransientLockRetry(transientLockRetries, () -> requiresNewTxTemplate.executeWithoutResult(st -> {
                        PortfolioEntity lockedPortfolio = portfolioRepository.findByIdForUpdate(ctx.portfolioId()).orElseThrow();
                        PaperOrderEntity ord = paperOrderRepository.findByIdForUpdate(ordId).orElse(null);
                        if (ord == null || !PaperTradingSupport.OPEN_ORDER_STATUSES.contains(ord.getStatus())) {
                            return;
                        }
                        if (ord.getIntent() == OrderIntent.ENTRY) {
                            boolean released = portfolioRiskManager.releasePaperReservationIfActive(
                                lockedPortfolio,
                                ord.getIdempotencyKey(),
                                "EMERGENCY_PAPER_CLOSE: " + cleanReason,
                                actorUserId,
                                authorities,
                                sourceIp,
                                corrId
                            );
                            if (released) {
                                releasedReservationsCount.incrementAndGet();
                            }
                        }
                        ord.setStatus(OrderStatus.CANCELLED);
                        ord.setRejectionReason(PaperTradingSupport.truncate("EMERGENCY_PAPER_CLOSE: " + cleanReason, 255));
                        paperOrderRepository.saveAndFlush(ord);
                        cancelledCount.incrementAndGet();
                    }));
                } catch (RuntimeException ex) {
                    failedOperations.incrementAndGet();
                    failureDetails.add("Order#" + ordId + ": " + ex.getMessage());
                }
            }
        }

        // Phase 3: Paginate ALL OPEN paper positions via ascending ID cursor (zero 100-cap truncation)
        long afterPosId = 0L;
        while (true) {
            Long batchAfterId = afterPosId;
            List<Long> posIdsBatch = requiresNewTxTemplate.execute(st -> {
                Slice<PaperPositionEntity> slice = paperPositionRepository
                    .findByPortfolio_IdAndStatusAndIdGreaterThanOrderByIdAsc(
                        ctx.portfolioId(),
                        PositionStatus.OPEN,
                        batchAfterId,
                        PageRequest.of(0, 100)
                    );
                return slice.getContent().stream().map(PaperPositionEntity::getId).toList();
            });
            if (posIdsBatch == null || posIdsBatch.isEmpty()) {
                break;
            }
            for (Long posId : posIdsBatch) {
                afterPosId = Math.max(afterPosId, posId);
                try {
                    executeWithTransientLockRetry(transientLockRetries, () -> requiresNewTxTemplate.executeWithoutResult(st -> {
                        portfolioRepository.findByIdForUpdate(ctx.portfolioId()).orElseThrow();
                        PaperPositionEntity pos = paperPositionRepository.findByIdForUpdate(posId).orElse(null);
                        if (pos == null || pos.getStatus() != PositionStatus.OPEN) {
                            return;
                        }
                        BigDecimal closePrice = resolveEmergencyExitPrice(pos, request);
                        if (closePrice == null || closePrice.compareTo(BigDecimal.ZERO) <= 0) {
                            throw new BusinessRuleViolationException(
                                "INVALID_EMERGENCY_EXIT_PRICE",
                                "Unable to resolve positive emergency exit price for position " + pos.getExternalUuid() + "."
                            );
                        }
                        String idempKey = "paper-em-close:" + pos.getExternalUuid();
                        var existingOrder = paperOrderRepository.findByIdempotencyKeyForUpdate(idempKey);
                        if (existingOrder.isPresent()) {
                            return;
                        }
                        TradeSide exitSide = pos.getDirection() == TradeSide.LONG ? TradeSide.SHORT : TradeSide.LONG;

                        PaperOrderEntity exitOrder = new PaperOrderEntity();
                        exitOrder.setExternalUuid(UuidV7Generator.generate());
                        exitOrder.setPaperTradingSession(pos.getPaperTradingSession());
                        exitOrder.setPaperPosition(pos);
                        exitOrder.setInstrument(pos.getInstrument());
                        exitOrder.setClientOrderId("PXE-" + UuidV7Generator.generate().toString().replace("-", "").substring(0, 22));
                        exitOrder.setIdempotencyKey(idempKey);
                        exitOrder.setCorrelationId(corrId);
                        exitOrder.setDirection(exitSide);
                        exitOrder.setIntent(OrderIntent.EXIT);
                        exitOrder.setOrderType(OrderType.MARKET);
                        exitOrder.setQuantity(pos.getQuantity().setScale(12, RoundingMode.UNNECESSARY));
                        exitOrder.setFilledQuantity(pos.getQuantity().setScale(12, RoundingMode.UNNECESSARY));
                        exitOrder.setRemainingQuantity(PaperTradingSupport.ZERO_12);
                        exitOrder.setRequestedPrice(closePrice);
                        exitOrder.setSimulatedAvgFillPrice(closePrice);
                        exitOrder.setStatus(OrderStatus.FILLED);
                        PaperOrderEntity savedOrder = paperOrderRepository.saveAndFlush(exitOrder);

                        PaperOrderFillEntity fill = new PaperOrderFillEntity();
                        fill.setExternalUuid(UuidV7Generator.generate());
                        fill.setPaperOrder(savedOrder);
                        fill.setFillSequence((short) 1);
                        fill.setFillQty(pos.getQuantity().setScale(12, RoundingMode.UNNECESSARY));
                        fill.setFillPrice(closePrice);
                        fill.setSimulatedFee(PaperTradingSupport.ZERO_8);
                        fill.setSimulatedSlippageBps(BigDecimal.ZERO.setScale(6, RoundingMode.UNNECESSARY));
                        fill.setFilledAtUtc(nowUtc);
                        fillRepository.saveAndFlush(fill);

                        paperPositionService.applyEmergencyExitFillToPosition(
                            savedOrder,
                            pos.getQuantity().setScale(12, RoundingMode.UNNECESSARY),
                            closePrice,
                            PaperTradingSupport.ZERO_8,
                            PaperTradingSupport.ZERO_8,
                            savedOrder.getIdempotencyKey() + ":fill",
                            nowUtc,
                            actorUserId,
                            authorities,
                            sourceIp,
                            corrId
                        );
                        closedPositions.incrementAndGet();
                    }));
                } catch (RuntimeException ex) {
                    failedOperations.incrementAndGet();
                    failureDetails.add("Position#" + posId + ": " + ex.getMessage());
                }
            }
        }

        // Phase 4 (REQUIRES_NEW): Lock portfolio + close execution, verify unresolved remainder,
        // and persist durable outcome & evidence serialized with EmergencyStopService.
        Instant finishedUtc = utcClock.instant();
        return requiresNewTxTemplate.execute(st -> {
            PortfolioEntity portfolio = portfolioRepository.findByIdForUpdate(ctx.portfolioId()).orElseThrow();
            UserEntity actor = userRepository.findById(actorUserId).orElseThrow();

            long remainingOpenOrders = paperOrderRepository.countByPaperTradingSession_Portfolio_IdAndStatusIn(
                ctx.portfolioId(), PaperTradingSupport.OPEN_ORDER_STATUSES
            );
            long remainingOpenPositions = paperPositionRepository.countByPortfolio_IdAndStatusIn(
                ctx.portfolioId(), List.of(PositionStatus.OPEN)
            );
            boolean completed = failedOperations.get() == 0
                && remainingOpenOrders == 0
                && remainingOpenPositions == 0;
            PaperEmergencyCloseStatus finalExecStatus = completed
                ? PaperEmergencyCloseStatus.COMPLETED
                : ((cancelledCount.get() > 0 || releasedReservationsCount.get() > 0
                    || closedPositions.get() > 0 || ctx.haltedSessions() > 0)
                    ? PaperEmergencyCloseStatus.PARTIAL_FAILURE
                    : PaperEmergencyCloseStatus.FAILED);

            PaperEmergencyCloseExecutionEntity exec = emergencyCloseExecutionRepository
                .findByIdForUpdate(ctx.executionId()).orElseThrow();
            exec.setExecutionStatus(finalExecStatus);
            exec.setCancelledOrdersCount(cancelledCount.get());
            exec.setReleasedReservationsCount(releasedReservationsCount.get());
            exec.setClosedPositionsCount(closedPositions.get());
            exec.setFailedOperationsCount(failedOperations.get());
            exec.setUnresolvedOrdersCount((int) remainingOpenOrders);
            exec.setUnresolvedPositionsCount((int) remainingOpenPositions);
            exec.setFailureDetailsJson(failureDetails.isEmpty() ? null : serializeJsonList(failureDetails));
            exec.setCompletedAtUtc(completed ? finishedUtc : null);
            exec.setUpdatedAtUtc(finishedUtc);
            emergencyCloseExecutionRepository.saveAndFlush(exec);

            String summary = (completed
                ? "Controlled simulated PAPER emergency close completed (LIVE trading untouched & disabled): "
                : "Controlled simulated PAPER emergency close finished with PARTIAL/UNRESOLVED operations ("
                    + finalExecStatus + ") — retry safe; emergency lock remains ACTIVE: ")
                + closedPositions.get() + " paper position(s) closed, "
                + cancelledCount.get() + " pending order(s) cancelled, "
                + releasedReservationsCount.get() + " risk reservation(s) released, "
                + ctx.haltedSessions() + " session(s) transitioned to HALTED_BY_RISK"
                + (completed ? "." : " (unresolvedOrders=" + remainingOpenOrders
                    + ", unresolvedPositions=" + remainingOpenPositions + ").");

            securityAuditService.recordSecurityAndAudit(
                actor, AuditActorType.RISK_ENGINE, null,
                "PAPER_CONTROLLED_EMERGENCY_CLOSE",
                SecurityEventSeverity.CRITICAL,
                completed ? SecurityEventOutcome.SUCCESS : SecurityEventOutcome.FAILURE,
                "PORTFOLIO", ctx.portfolioUuidStr(),
                summary,
                null,
                Map.ofEntries(
                    Map.entry("completed", completed),
                    Map.entry("executionStatus", finalExecStatus.name()),
                    Map.entry("closedPositions", closedPositions.get()),
                    Map.entry("cancelledOrders", cancelledCount.get()),
                    Map.entry("releasedReservations", releasedReservationsCount.get()),
                    Map.entry("haltedSessions", ctx.haltedSessions()),
                    Map.entry("failedOperations", failedOperations.get()),
                    Map.entry("unresolvedOrders", remainingOpenOrders),
                    Map.entry("unresolvedPositions", remainingOpenPositions),
                    Map.entry("transientLockRetries", transientLockRetries.get()),
                    Map.entry("emergencyStopUuid", ctx.stopEventUuidStr()),
                    Map.entry("liveExecutionDisabled", true)
                ),
                sourceIp, corrId
            );

            evidenceService.recordEvidence(
                portfolio, null, null,
                completed ? "EMERGENCY_CLOSE" : "EMERGENCY_CLOSE_PARTIAL_FAILURE",
                ctx.stopEventUuidStr(),
                corrId,
                Map.ofEntries(
                    Map.entry("reason", cleanReason),
                    Map.entry("completed", completed),
                    Map.entry("executionStatus", finalExecStatus.name()),
                    Map.entry("closedPositions", closedPositions.get()),
                    Map.entry("cancelledOrders", cancelledCount.get()),
                    Map.entry("releasedReservations", releasedReservationsCount.get()),
                    Map.entry("haltedSessions", ctx.haltedSessions()),
                    Map.entry("failedOperations", failedOperations.get()),
                    Map.entry("unresolvedOrders", remainingOpenOrders),
                    Map.entry("unresolvedPositions", remainingOpenPositions),
                    Map.entry("transientLockRetries", transientLockRetries.get()),
                    Map.entry("liveExecutionDisabled", true)
                ),
                null
            );

            notificationService.emitOperationalAlert(
                ctx.ownerUserId(),
                "PAPER_EMERGENCY_CLOSE",
                OperationalAlertSeverity.CRITICAL,
                "PAPER_RISK_MONITOR",
                completed
                    ? "CRITICAL: Controlled Paper Emergency Close Executed"
                    : "CRITICAL: Controlled Paper Emergency Close Incomplete (" + finalExecStatus + ")",
                summary,
                Map.of(
                    "portfolioUuid", ctx.portfolioUuidStr(),
                    "completed", completed,
                    "closedPositions", closedPositions.get(),
                    "cancelledOrders", cancelledCount.get(),
                    "releasedReservations", releasedReservationsCount.get(),
                    "haltedSessions", ctx.haltedSessions(),
                    "unresolvedPositions", remainingOpenPositions
                ),
                "em-close:" + ctx.executionUuidStr(),
                corrId,
                null,
                null,
                null
            );

            return new PaperEmergencyCloseResponse(
                ctx.portfolioUuidStr(),
                ctx.stopEventUuidStr(),
                cancelledCount.get(),
                closedPositions.get(),
                ctx.haltedSessions(),
                true,
                summary,
                finishedUtc,
                completed,
                finalExecStatus.name(),
                ctx.executionUuidStr(),
                releasedReservationsCount.get(),
                failedOperations.get(),
                (int) remainingOpenOrders,
                (int) remainingOpenPositions
            );
        });
    }

    private static void executeWithTransientLockRetry(AtomicInteger retryCounter, Runnable action) {
        int attempt = 0;
        while (true) {
            try {
                action.run();
                return;
            } catch (TransientDataAccessException ex) {
                attempt++;
                if (attempt >= MAX_TRANSIENT_LOCK_RETRIES) {
                    throw ex;
                }
                retryCounter.incrementAndGet();
                try {
                    Thread.sleep(15L * attempt);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw ex;
                }
            }
        }
    }

    private BigDecimal resolveEmergencyExitPrice(PaperPositionEntity pos, TriggerPaperEmergencyCloseRequest req) {
        String sym = pos.getInstrument().getSymbol().toUpperCase(Locale.ROOT);
        if (sym.startsWith("BTC") && req.fallbackMarkPriceBtc() != null) {
            if (req.fallbackMarkPriceBtc().compareTo(BigDecimal.ZERO) <= 0) {
                throw new BusinessRuleViolationException("INVALID_EMERGENCY_EXIT_PRICE", "Fallback BTC price must be positive.");
            }
            return req.fallbackMarkPriceBtc().setScale(8, RoundingMode.HALF_UP);
        }
        if (sym.startsWith("ETH") && req.fallbackMarkPriceEth() != null) {
            if (req.fallbackMarkPriceEth().compareTo(BigDecimal.ZERO) <= 0) {
                throw new BusinessRuleViolationException("INVALID_EMERGENCY_EXIT_PRICE", "Fallback ETH price must be positive.");
            }
            return req.fallbackMarkPriceEth().setScale(8, RoundingMode.HALF_UP);
        }
        if (sym.startsWith("PAXG") && req.fallbackMarkPricePaxg() != null) {
            if (req.fallbackMarkPricePaxg().compareTo(BigDecimal.ZERO) <= 0) {
                throw new BusinessRuleViolationException("INVALID_EMERGENCY_EXIT_PRICE", "Fallback PAXG price must be positive.");
            }
            return req.fallbackMarkPricePaxg().setScale(8, RoundingMode.HALF_UP);
        }
        return marketDataHealthService.findLatestValidMarkPrice(pos.getInstrument().getId())
            .or(() -> Optional.ofNullable(pos.getMarkPrice()))
            .orElse(pos.getEntryPrice())
            .setScale(8, RoundingMode.HALF_UP);
    }

    private String serializeJsonList(List<String> list) {
        try {
            return objectMapper.writeValueAsString(list);
        } catch (JacksonException ex) {
            return "[]";
        }
    }

    private RiskThresholds resolveThresholds(Long portfolioId) {
        Page<PaperTradingSessionEntity> page = sessionRepository.findByPortfolio_IdOrderByCreatedAtUtcDescIdDesc(
            portfolioId, PageRequest.of(0, 1)
        );
        if (!page.isEmpty()) {
            RiskConfigurationEntity rc = page.getContent().get(0).getRiskConfiguration();
            if (rc != null) {
                return new RiskThresholds(
                    rc.getDailyLossLimitPct(),
                    rc.getEmergencyLossLimitPct(),
                    rc.getMaxPortfolioDrawdownPct(),
                    rc.getMaxMarginUtilizationPct()
                );
            }
        }
        return new RiskThresholds(
            DEFAULT_DAILY_LOSS_PCT,
            DEFAULT_EMERGENCY_LOSS_PCT,
            DEFAULT_MAX_DRAWDOWN_PCT,
            DEFAULT_MAX_MARGIN_PCT
        );
    }

    private static boolean hasAuthority(Collection<? extends GrantedAuthority> authorities, String target) {
        if (authorities == null) {
            return false;
        }
        for (GrantedAuthority auth : authorities) {
            if (target.equals(auth.getAuthority())) {
                return true;
            }
        }
        return false;
    }

    private record RiskThresholds(
        BigDecimal dailyLossPct,
        BigDecimal emergencyLossPct,
        BigDecimal maxDrawdownPct,
        BigDecimal maxMarginPct
    ) {
    }

    private static final class StrategyAccumulator {
        final String strategyUuid;
        final String strategyName;
        final String strategyVersionUuid;
        final String versionSemver;
        final PaperSessionStatus sessionStatus;
        int openPositions = 0;
        BigDecimal grossExposure = PaperTradingSupport.ZERO_8;
        BigDecimal realizedNet = PaperTradingSupport.ZERO_8;
        BigDecimal unrealizedGross = PaperTradingSupport.ZERO_8;
        BigDecimal netCumulative = PaperTradingSupport.ZERO_8;

        StrategyAccumulator(
            String strategyUuid,
            String strategyName,
            String strategyVersionUuid,
            String versionSemver,
            PaperSessionStatus sessionStatus
        ) {
            this.strategyUuid = strategyUuid;
            this.strategyName = strategyName;
            this.strategyVersionUuid = strategyVersionUuid;
            this.versionSemver = versionSemver;
            this.sessionStatus = sessionStatus;
        }

        PaperStrategyRiskSummaryItem toItem() {
            return new PaperStrategyRiskSummaryItem(
                strategyUuid,
                strategyName,
                strategyVersionUuid,
                versionSemver,
                sessionStatus,
                openPositions,
                grossExposure.setScale(8, RoundingMode.HALF_UP),
                realizedNet.setScale(8, RoundingMode.HALF_UP),
                unrealizedGross.setScale(8, RoundingMode.HALF_UP),
                netCumulative.setScale(8, RoundingMode.HALF_UP)
            );
        }
    }
}
