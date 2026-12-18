package com.algoforge.service.execution.paper;

import com.algoforge.common.api.PagedData;
import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.exception.DuplicateResourceException;
import com.algoforge.common.exception.ResourceNotFoundException;
import com.algoforge.common.mapping.MappingSupport;
import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.entity.InstrumentEntity;
import com.algoforge.entity.PaperOrderEntity;
import com.algoforge.entity.PaperTradingSessionEntity;
import com.algoforge.entity.PortfolioEntity;
import com.algoforge.entity.RiskConfigurationEntity;
import com.algoforge.entity.StrategyVersionEntity;
import com.algoforge.entity.UserEntity;
import com.algoforge.enums.AccountScope;
import com.algoforge.enums.AuditActorType;
import com.algoforge.enums.OrderStatus;
import com.algoforge.enums.PaperSessionStatus;
import com.algoforge.enums.SecurityEventOutcome;
import com.algoforge.enums.SecurityEventSeverity;
import com.algoforge.enums.TradingMode;
import com.algoforge.repository.InstrumentRepository;
import com.algoforge.repository.PaperOrderRepository;
import com.algoforge.repository.PaperTradingSessionRepository;
import com.algoforge.repository.PortfolioRepository;
import com.algoforge.repository.RiskConfigurationRepository;
import com.algoforge.repository.StrategyVersionRepository;
import com.algoforge.repository.UserRepository;
import com.algoforge.service.audit.SecurityAuditService;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.CancelPaperOrderRequest;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.PaperOrderResponse;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.PaperTradingSessionResponse;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.SessionLifecycleActionRequest;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.StartPaperTradingSessionRequest;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.SubmitPaperEntryRequest;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.SubmitPaperExitRequest;
import com.algoforge.service.risk.PortfolioRiskManager;
import com.algoforge.service.risk.dto.RiskDtos.RiskEntryEvaluationRequest;
import com.algoforge.service.risk.dto.RiskDtos.RiskEvaluationDecision;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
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
 * Orchestrates paper trading sessions (start/pause/resume/stop/status), strict 10-step strategy
 * signal entry acceptance routed unconditionally through {@link PortfolioRiskManager}, and safe exits.
 */
@Service
public class PaperTradingService {

    private final UserRepository userRepository;
    private final PortfolioRepository portfolioRepository;
    private final StrategyVersionRepository strategyVersionRepository;
    private final RiskConfigurationRepository riskConfigurationRepository;
    private final InstrumentRepository instrumentRepository;
    private final PaperTradingSessionRepository sessionRepository;
    private final PaperOrderRepository paperOrderRepository;
    private final PortfolioRiskManager portfolioRiskManager;
    private final PaperOrderService paperOrderService;
    private final PaperMarketDataHealthService marketDataHealthService;
    private final PaperOperationalReconciliationService reconciliationService;
    private final PaperEvidenceCollectionService evidenceService;
    private final ObjectMapper objectMapper;
    private final SecurityAuditService securityAuditService;
    private final TransactionTemplate readOnlyTxTemplate;
    private final TransactionTemplate requiresNewTxTemplate;
    private final Clock utcClock;
    private final long maxMarketDataAgeSeconds;

    public PaperTradingService(
        UserRepository userRepository,
        PortfolioRepository portfolioRepository,
        StrategyVersionRepository strategyVersionRepository,
        RiskConfigurationRepository riskConfigurationRepository,
        InstrumentRepository instrumentRepository,
        PaperTradingSessionRepository sessionRepository,
        PaperOrderRepository paperOrderRepository,
        PortfolioRiskManager portfolioRiskManager,
        PaperOrderService paperOrderService,
        PaperMarketDataHealthService marketDataHealthService,
        PaperOperationalReconciliationService reconciliationService,
        PaperEvidenceCollectionService evidenceService,
        ObjectMapper objectMapper,
        SecurityAuditService securityAuditService,
        PlatformTransactionManager transactionManager,
        Clock utcClock,
        @Value("${algoforge.paper.max-market-data-age-seconds:60}") long maxMarketDataAgeSeconds
    ) {
        this.userRepository = userRepository;
        this.portfolioRepository = portfolioRepository;
        this.strategyVersionRepository = strategyVersionRepository;
        this.riskConfigurationRepository = riskConfigurationRepository;
        this.instrumentRepository = instrumentRepository;
        this.sessionRepository = sessionRepository;
        this.paperOrderRepository = paperOrderRepository;
        this.portfolioRiskManager = portfolioRiskManager;
        this.paperOrderService = paperOrderService;
        this.marketDataHealthService = marketDataHealthService;
        this.reconciliationService = reconciliationService;
        this.evidenceService = evidenceService;
        this.objectMapper = objectMapper;
        this.securityAuditService = securityAuditService;
        this.readOnlyTxTemplate = new TransactionTemplate(transactionManager);
        this.readOnlyTxTemplate.setReadOnly(true);
        this.requiresNewTxTemplate = new TransactionTemplate(transactionManager);
        this.requiresNewTxTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.utcClock = utcClock;
        this.maxMarketDataAgeSeconds = maxMarketDataAgeSeconds;
    }

    @Transactional
    @PreAuthorize("hasAnyAuthority('STRATEGY_DEPLOY_PAPER','PAPER_TRADE_EXECUTE')")
    public PaperTradingSessionResponse startSession(
        StartPaperTradingSessionRequest request,
        Long actorUserId,
        String sourceIp,
        String correlationId
    ) {
        Instant nowUtc = utcClock.instant();
        String corrId = PaperTradingSupport.resolveCorrelationId(correlationId);
        UserEntity actor = userRepository.findById(actorUserId)
            .orElseThrow(() -> new ResourceNotFoundException("User account was not found."));
        UUID portUuid = MappingSupport.parseUuid(request.portfolioUuid(), "portfolioUuid");
        UUID svUuid = MappingSupport.parseUuid(request.strategyVersionUuid(), "strategyVersionUuid");
        UUID rcUuid = MappingSupport.parseUuid(request.riskConfigurationUuid(), "riskConfigurationUuid");

        PortfolioEntity portfolio = portfolioRepository.findByExternalUuidForUpdate(portUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Paper portfolio was not found."));
        PaperTradingSupport.enforcePortfolioOwner(portfolio, actorUserId, "Only the portfolio owner may start paper trading.");
        if (portfolio.getAccountScope() != AccountScope.PAPER) {
            throw new BusinessRuleViolationException("PAPER_SCOPE_REQUIRED", "Paper trading cannot run on a LIVE portfolio.");
        }
        if (!Boolean.TRUE.equals(portfolio.getIsActive())) {
            throw new BusinessRuleViolationException("PORTFOLIO_INACTIVE", "Cannot start paper trading on a disabled portfolio.");
        }

        StrategyVersionEntity version = strategyVersionRepository.findByExternalUuid(svUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Strategy version was not found."));
        PaperTradingSupport.enforceStrategyEligibleForPaper(version, actorUserId);

        RiskConfigurationEntity riskConfig = riskConfigurationRepository.findByExternalUuid(rcUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Risk configuration was not found."));
        if (!Boolean.TRUE.equals(riskConfig.getIsActive())
            || riskConfig.getRiskProfile().getTradingMode() != TradingMode.PAPER) {
            throw new BusinessRuleViolationException(
                "INVALID_PAPER_RISK_CONFIGURATION",
                "Paper trading requires an active PAPER risk configuration."
            );
        }

        if (sessionRepository.findTop1ByPortfolio_IdAndStrategyVersion_IdAndSessionStatusInOrderByIdDesc(
            portfolio.getId(), version.getId(), List.of(PaperSessionStatus.RUNNING, PaperSessionStatus.PAUSED)
        ).isPresent()) {
            throw new DuplicateResourceException(
                "ACTIVE_PAPER_SESSION_EXISTS",
                "An active/paused paper session already exists for this portfolio and strategy version."
            );
        }

        BigDecimal lev = MappingSupport.requireScaleAtMost(request.leverage(), 4, "leverage");
        BigDecimal riskPct = MappingSupport.requireScaleAtMost(request.riskPerTradePct(), 4, "riskPerTradePct");

        PaperTradingSessionEntity session = new PaperTradingSessionEntity();
        session.setExternalUuid(UuidV7Generator.generate());
        session.setUser(actor);
        session.setStrategyVersion(version);
        session.setRiskConfiguration(riskConfig);
        session.setPortfolio(portfolio);
        session.setSessionStatus(PaperSessionStatus.RUNNING);
        session.setLeverage(lev);
        session.setRiskPerTradePct(riskPct);
        session.setStartedAtUtc(nowUtc);
        session.setConfigSnapshotJson(serializeSessionConfigSnapshot(portfolio, version, riskConfig, lev, riskPct));
        PaperTradingSessionEntity saved = sessionRepository.saveAndFlush(session);

        evidenceService.recordEvidence(
            portfolio, saved, version,
            "SESSION_STARTED",
            saved.getExternalUuid().toString(),
            corrId,
            Map.of(
                "leverage", lev.toPlainString(),
                "riskPerTradePct", riskPct.toPlainString(),
                "strategyVersionUuid", version.getExternalUuid().toString(),
                "specSha256", version.getSpecSha256()
            ),
            null
        );

        securityAuditService.recordSecurityAndAudit(
            actor, AuditActorType.USER, null,
            "PAPER_TRADING_SESSION_STARTED", SecurityEventSeverity.INFO, SecurityEventOutcome.SUCCESS,
            "PAPER_TRADING_SESSION", saved.getExternalUuid().toString(),
            "Started paper trading session for strategy version " + version.getExternalUuid(),
            null, Map.of("leverage", lev.toPlainString(), "riskPerTradePct", riskPct.toPlainString()),
            sourceIp, corrId
        );
        return PaperTradingSupport.toSessionResponse(saved);
    }

    @Transactional
    @PreAuthorize("hasAuthority('PAPER_TRADE_EXECUTE')")
    public PaperTradingSessionResponse pauseSession(
        UUID sessionUuid,
        SessionLifecycleActionRequest request,
        Long actorUserId,
        String sourceIp,
        String correlationId
    ) {
        Long portfolioId = sessionRepository.findPortfolioIdByExternalUuid(sessionUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Paper trading session was not found."));
        portfolioRepository.findByIdForUpdate(portfolioId)
            .orElseThrow(() -> new ResourceNotFoundException("Paper portfolio was not found."));
        PaperTradingSessionEntity session = sessionRepository.findByExternalUuidForUpdate(sessionUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Paper trading session was not found."));
        PaperTradingSupport.enforcePortfolioOwner(session.getPortfolio(), actorUserId, "Only the owner may pause paper sessions.");
        if (session.getSessionStatus() != PaperSessionStatus.RUNNING) {
            throw new BusinessRuleViolationException("INVALID_SESSION_TRANSITION", "Only RUNNING sessions can be paused.");
        }
        session.setSessionStatus(PaperSessionStatus.PAUSED);
        PaperTradingSessionEntity saved = sessionRepository.saveAndFlush(session);
        evidenceService.recordEvidence(
            saved.getPortfolio(), saved, saved.getStrategyVersion(),
            "SESSION_PAUSED",
            saved.getExternalUuid().toString(),
            PaperTradingSupport.resolveCorrelationId(correlationId),
            Map.of("reason", request.reason().trim()),
            null
        );

        securityAuditService.recordSecurityAndAudit(
            session.getPortfolio().getUser(), AuditActorType.USER, null,
            "PAPER_TRADING_SESSION_PAUSED", SecurityEventSeverity.INFO, SecurityEventOutcome.SUCCESS,
            "PAPER_TRADING_SESSION", saved.getExternalUuid().toString(),
            "Paused paper trading session: " + request.reason().trim(),
            Map.of("status", "RUNNING"), Map.of("status", "PAUSED"),
            sourceIp, PaperTradingSupport.resolveCorrelationId(correlationId)
        );
        return PaperTradingSupport.toSessionResponse(saved);
    }

    @Transactional
    @PreAuthorize("hasAuthority('PAPER_TRADE_EXECUTE')")
    public PaperTradingSessionResponse resumeSession(
        UUID sessionUuid,
        SessionLifecycleActionRequest request,
        Long actorUserId,
        String sourceIp,
        String correlationId
    ) {
        Long portfolioId = sessionRepository.findPortfolioIdByExternalUuid(sessionUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Paper trading session was not found."));
        portfolioRepository.findByIdForUpdate(portfolioId)
            .orElseThrow(() -> new ResourceNotFoundException("Paper portfolio was not found."));
        PaperTradingSessionEntity session = sessionRepository.findByExternalUuidForUpdate(sessionUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Paper trading session was not found."));
        PaperTradingSupport.enforcePortfolioOwner(session.getPortfolio(), actorUserId, "Only the owner may resume paper sessions.");
        if (session.getSessionStatus() != PaperSessionStatus.PAUSED) {
            throw new BusinessRuleViolationException("INVALID_SESSION_TRANSITION", "Only PAUSED sessions can be resumed.");
        }
        if (!Boolean.TRUE.equals(session.getPortfolio().getIsActive())) {
            throw new BusinessRuleViolationException("PORTFOLIO_INACTIVE", "Cannot resume paper session on disabled portfolio.");
        }
        PaperTradingSupport.enforceStrategyEligibleForPaper(session.getStrategyVersion(), actorUserId);

        session.setSessionStatus(PaperSessionStatus.RUNNING);
        PaperTradingSessionEntity saved = sessionRepository.saveAndFlush(session);
        evidenceService.recordEvidence(
            saved.getPortfolio(), saved, saved.getStrategyVersion(),
            "SESSION_RESUMED",
            saved.getExternalUuid().toString(),
            PaperTradingSupport.resolveCorrelationId(correlationId),
            Map.of("reason", request.reason().trim()),
            null
        );

        securityAuditService.recordSecurityAndAudit(
            session.getPortfolio().getUser(), AuditActorType.USER, null,
            "PAPER_TRADING_SESSION_RESUMED", SecurityEventSeverity.INFO, SecurityEventOutcome.SUCCESS,
            "PAPER_TRADING_SESSION", saved.getExternalUuid().toString(),
            "Resumed paper trading session: " + request.reason().trim(),
            Map.of("status", "PAUSED"), Map.of("status", "RUNNING"),
            sourceIp, PaperTradingSupport.resolveCorrelationId(correlationId)
        );
        return PaperTradingSupport.toSessionResponse(saved);
    }

    @Transactional
    @PreAuthorize("hasAuthority('PAPER_TRADE_EXECUTE')")
    public PaperTradingSessionResponse stopSession(
        UUID sessionUuid,
        SessionLifecycleActionRequest request,
        Long actorUserId,
        Collection<? extends GrantedAuthority> authorities,
        String sourceIp,
        String correlationId
    ) {
        Instant nowUtc = utcClock.instant();
        String corrId = PaperTradingSupport.resolveCorrelationId(correlationId);
        Long portfolioId = sessionRepository.findPortfolioIdByExternalUuid(sessionUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Paper trading session was not found."));
        portfolioRepository.findByIdForUpdate(portfolioId)
            .orElseThrow(() -> new ResourceNotFoundException("Paper portfolio was not found."));
        PaperTradingSessionEntity session = sessionRepository.findByExternalUuidForUpdate(sessionUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Paper trading session was not found."));
        PaperTradingSupport.enforcePortfolioOwner(session.getPortfolio(), actorUserId, "Only the owner may stop paper sessions.");
        if (session.getSessionStatus() == PaperSessionStatus.STOPPED) {
            throw new BusinessRuleViolationException("SESSION_ALREADY_STOPPED", "Paper session is already stopped.");
        }

        // Cancel pending entry orders on stop cleanly while preserving open positions
        List<PaperOrderEntity> pendingOrders = paperOrderRepository.findBySessionIdAndStatusInForUpdate(
            session.getId(), PaperTradingSupport.OPEN_ORDER_STATUSES, PageRequest.of(0, 100)
        );
        for (PaperOrderEntity pending : pendingOrders) {
            paperOrderService.cancelOrder(
                pending.getExternalUuid(),
                new CancelPaperOrderRequest("Session stopped: " + request.reason().trim()),
                actorUserId, authorities, sourceIp, corrId
            );
        }

        session.setSessionStatus(PaperSessionStatus.STOPPED);
        session.setStoppedAtUtc(nowUtc);
        PaperTradingSessionEntity saved = sessionRepository.saveAndFlush(session);
        evidenceService.recordEvidence(
            saved.getPortfolio(), saved, saved.getStrategyVersion(),
            "SESSION_STOPPED",
            saved.getExternalUuid().toString(),
            corrId,
            Map.of("reason", request.reason().trim(), "cancelledOrders", pendingOrders.size()),
            null
        );

        securityAuditService.recordSecurityAndAudit(
            session.getPortfolio().getUser(), AuditActorType.USER, null,
            "PAPER_TRADING_SESSION_STOPPED", SecurityEventSeverity.WARNING, SecurityEventOutcome.SUCCESS,
            "PAPER_TRADING_SESSION", saved.getExternalUuid().toString(),
            "Stopped paper trading session (" + pendingOrders.size() + " pending orders cancelled): " + request.reason().trim(),
            null, Map.of("status", "STOPPED", "cancelledOrders", pendingOrders.size()),
            sourceIp, corrId
        );
        return PaperTradingSupport.toSessionResponse(saved);
    }

    /**
     * Strict 10-step signal-to-paper-order acceptance pipeline routing every entry unconditionally
     * through {@link PortfolioRiskManager}. Non-transactional orchestration across risk gate and
     * order persistence ensures risk breach events/locks commit cleanly even when entry is denied.
     */
    @PreAuthorize("hasAuthority('PAPER_TRADE_EXECUTE')")
    public PaperOrderResponse submitEntrySignal(
        SubmitPaperEntryRequest request,
        Long actorUserId,
        Collection<? extends GrantedAuthority> authorities,
        String sourceIp,
        String correlationId
    ) {
        Instant nowUtc = utcClock.instant();
        String corrId = PaperTradingSupport.resolveCorrelationId(correlationId);

        // Pre-validate steps 1..7 inside explicit read-only tx before hitting PortfolioRiskManager
        EntryPrecheckContext ctx = readOnlyTxTemplate.execute(
            status -> precheckEntry(request, actorUserId, nowUtc)
        );
        if (ctx != null && ctx.existingReplay() != null) {
            return ctx.existingReplay();
        }

        BigDecimal estimatedFeeRate = request.costAssumptions().configuredFeeRateBps()
            .divide(PaperTradingSupport.TEN_THOUSAND, 12, RoundingMode.HALF_UP);
        BigDecimal estFeeAmount = request.quantity().multiply(request.requestedPrice())
            .multiply(estimatedFeeRate).setScale(8, RoundingMode.HALF_UP);

        // Step 8: Invoke central PortfolioRiskManager (commits RiskEvent / EmergencyStop cleanly even if REJECT!)
        RiskEvaluationDecision riskDecision = portfolioRiskManager.evaluateEntry(
            new RiskEntryEvaluationRequest(
                ctx.portfolioUuid().toString(),
                AccountScope.PAPER,
                ctx.strategyVersionUuid().toString(),
                ctx.instrumentUuid().toString(),
                request.contractSpecUuid(),
                false,
                request.direction(),
                request.requestedPrice(),
                request.stopLossPrice(),
                request.quantity(),
                ctx.sessionLeverage(),
                estFeeAmount,
                request.costAssumptions().configuredSlippageBps(),
                request.idempotencyKey().trim(),
                true,
                request.profileCode()
            ),
            actorUserId, authorities, sourceIp, corrId
        );

        // Step 9: Reject entry if central risk gate denied (risk event & any emergency lock already persisted!)
        if (!riskDecision.allowed()) {
            throw new BusinessRuleViolationException(
                "RISK_GATE_REJECTED",
                riskDecision.reasonSummary() + " Reasons: " + String.join(", ", riskDecision.reasonCodes())
            );
        }

        // Step 10: Persist paper order atomically verifying reservation cannot be bypassed.
        // If authoritative persistence checks fail after provisional reservation in Step 8,
        // release the provisional reservation cleanly so zero PENDING reservation leaks.
        String cleanIdemp = request.idempotencyKey().trim();
        PaperOrderResponse orderResp;
        try {
            orderResp = paperOrderService.createApprovedEntryOrder(request, riskDecision, actorUserId, sourceIp, corrId);
        } catch (RuntimeException ex) {
            releaseProvisionalReservationOnRejection(
                ctx.portfolioUuid(), cleanIdemp, actorUserId, authorities, sourceIp, corrId
            );
            throw ex;
        }
        PortfolioEntity portRef = portfolioRepository.findByExternalUuid(ctx.portfolioUuid()).orElse(null);
        PaperTradingSessionEntity sessRef = sessionRepository.findByExternalUuid(MappingSupport.parseUuid(request.sessionUuid(), "sessionUuid")).orElse(null);
        if (portRef != null && sessRef != null) {
            evidenceService.recordEvidence(
                portRef, sessRef, sessRef.getStrategyVersion(),
                "ORDER_SUBMITTED",
                orderResp.externalUuid(),
                corrId,
                Map.of(
                    "instrumentSymbol", orderResp.instrumentSymbol(),
                    "direction", orderResp.direction().name(),
                    "quantity", orderResp.quantity().toPlainString(),
                    "requestedPrice", orderResp.requestedPrice().toPlainString()
                ),
                null
            );
        }
        return orderResp;
    }

    @PreAuthorize("hasAuthority('PAPER_TRADE_EXECUTE')")
    public PaperOrderResponse submitExitOrder(
        SubmitPaperExitRequest request,
        Long actorUserId,
        String sourceIp,
        String correlationId
    ) {
        Instant nowUtc = utcClock.instant();
        PaperTradingSupport.validateMarketObservation(request.marketObservation(), nowUtc, maxMarketDataAgeSeconds, null);
        return paperOrderService.createExitOrder(request, actorUserId, sourceIp, correlationId);
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('PAPER_READ')")
    public PaperTradingSessionResponse getSession(UUID sessionUuid, Long actorUserId, boolean canAuditRead) {
        PaperTradingSessionEntity session = sessionRepository.findByExternalUuid(sessionUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Paper trading session was not found."));
        PaperTradingSupport.enforcePortfolioReadable(
            session.getPortfolio(), actorUserId, canAuditRead, "You do not have permission to view this paper session."
        );
        return PaperTradingSupport.toSessionResponse(session);
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('PAPER_READ')")
    public PagedData<PaperTradingSessionResponse> listSessions(
        UUID portfolioUuid,
        Long actorUserId,
        boolean canAuditRead,
        Pageable pageable
    ) {
        PortfolioEntity portfolio = portfolioRepository.findByExternalUuid(portfolioUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Portfolio was not found."));
        PaperTradingSupport.enforcePortfolioReadable(
            portfolio, actorUserId, canAuditRead, "You do not have permission to list paper sessions."
        );
        Page<PaperTradingSessionEntity> page = sessionRepository
            .findByPortfolio_IdOrderByCreatedAtUtcDescIdDesc(portfolio.getId(), pageable);
        return PagedData.fromPage(page, PaperTradingSupport::toSessionResponse);
    }

    @Transactional(readOnly = true)
    protected EntryPrecheckContext precheckEntry(
        SubmitPaperEntryRequest request,
        Long actorUserId,
        Instant nowUtc
    ) {
        UUID sessionUuid = MappingSupport.parseUuid(request.sessionUuid(), "sessionUuid");
        UUID instrumentUuid = MappingSupport.parseUuid(request.instrumentUuid(), "instrumentUuid");

        PaperTradingSessionEntity session = sessionRepository.findByExternalUuid(sessionUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Paper trading session was not found."));
        PortfolioEntity portfolio = session.getPortfolio();
        PaperTradingSupport.enforcePortfolioOwner(portfolio, actorUserId, "Only the owner may submit paper entries.");
        if (portfolio.getAccountScope() != AccountScope.PAPER) {
            throw new BusinessRuleViolationException("PAPER_SCOPE_REQUIRED", "Paper entries require a PAPER portfolio.");
        }
        if (!Boolean.TRUE.equals(portfolio.getIsActive())) {
            throw new BusinessRuleViolationException("PORTFOLIO_INACTIVE", "Cannot trade on a disabled portfolio.");
        }
        if (session.getSessionStatus() != PaperSessionStatus.RUNNING) {
            throw new BusinessRuleViolationException(
                "PAPER_SESSION_NOT_RUNNING",
                "Paper session is not RUNNING (status=" + session.getSessionStatus() + ")."
            );
        }

        StrategyVersionEntity version = session.getStrategyVersion();
        PaperTradingSupport.enforceStrategyEligibleForPaper(version, actorUserId);

        InstrumentEntity instrument = instrumentRepository.findByExternalUuid(instrumentUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Instrument was not found."));
        PaperTradingSupport.enforcePaperInstrument(instrument);

        // Step 6: Validate market observation freshness and validity
        PaperTradingSupport.validateMarketObservation(
            request.marketObservation(), nowUtc, maxMarketDataAgeSeconds, null
        );

        String cleanIdemp = request.idempotencyKey().trim();
        var existingOpt = paperOrderRepository.findByIdempotencyKey(cleanIdemp);
        if (existingOpt.isPresent()) {
            PaperOrderEntity existing = existingOpt.get();
            paperOrderService.enforceNotAmbiguous(existing);
            if (existing.getPaperTradingSession().getId().equals(session.getId())
                && existing.getInstrument().getId().equals(instrument.getId())
                && existing.getDirection() == request.direction()
                && existing.getQuantity().compareTo(request.quantity()) == 0) {
                // Step 6b: Enforce fail-closed market-data health & accounting reconciliation gates for new entries
        marketDataHealthService.assertHealthyForEntry(instrument);
        reconciliationService.assertPortfolioNotBlocked(portfolio.getId());

        return new EntryPrecheckContext(
                    portfolio.getExternalUuid(),
                    version.getExternalUuid(),
                    instrument.getExternalUuid(),
                    session.getLeverage(),
                    PaperTradingSupport.toOrderResponse(existing, false)
                );
            }
            throw new DuplicateResourceException(
                "DUPLICATE_PAPER_ORDER_IDEMPOTENCY",
                "Idempotency key already used with different payload."
            );
        }

        // Step 6b: Enforce fail-closed market-data health & accounting reconciliation gates for new entries
        marketDataHealthService.assertHealthyForEntry(instrument);
        reconciliationService.assertPortfolioNotBlocked(portfolio.getId());

        return new EntryPrecheckContext(
            portfolio.getExternalUuid(),
            version.getExternalUuid(),
            instrument.getExternalUuid(),
            session.getLeverage(),
            null
        );
    }

    private void releaseProvisionalReservationOnRejection(
        UUID portfolioUuid,
        String cleanIdempKey,
        Long actorUserId,
        Collection<? extends GrantedAuthority> authorities,
        String sourceIp,
        String corrId
    ) {
        try {
            requiresNewTxTemplate.executeWithoutResult(st -> {
                if (paperOrderRepository.findByIdempotencyKeyForUpdate(cleanIdempKey).isPresent()) {
                    return;
                }
                PortfolioEntity lockedPortfolio = portfolioRepository.findByExternalUuidForUpdate(portfolioUuid)
                    .orElse(null);
                if (lockedPortfolio == null) {
                    return;
                }
                portfolioRiskManager.releasePaperReservationIfActive(
                    lockedPortfolio,
                    cleanIdempKey,
                    "Released provisional risk reservation after authoritative entry rejection",
                    actorUserId,
                    authorities,
                    sourceIp,
                    corrId
                );
            });
        } catch (RuntimeException ignored) {
            // Preserve the primary business rejection exception cleanly.
        }
    }

    private String serializeSessionConfigSnapshot(
        PortfolioEntity portfolio,
        StrategyVersionEntity version,
        RiskConfigurationEntity riskConfig,
        BigDecimal leverage,
        BigDecimal riskPerTradePct
    ) {
        Map<String, Object> snap = new java.util.LinkedHashMap<>();
        snap.put("portfolioUuid", portfolio.getExternalUuid().toString());
        snap.put("strategyVersionUuid", version.getExternalUuid().toString());
        snap.put("versionSemver", version.getVersionSemver());
        snap.put("specSha256", version.getSpecSha256());
        snap.put("riskConfigurationUuid", riskConfig.getExternalUuid().toString());
        snap.put("leverage", leverage);
        snap.put("riskPerTradePct", riskPerTradePct);
        snap.put("dailyLossLimitPct", riskConfig.getDailyLossLimitPct());
        snap.put("emergencyLossLimitPct", riskConfig.getEmergencyLossLimitPct());
        snap.put("maxPortfolioDrawdownPct", riskConfig.getMaxPortfolioDrawdownPct());
        snap.put("maxMarginUtilizationPct", riskConfig.getMaxMarginUtilizationPct());
        snap.put("tradingDayTimezone", riskConfig.getTradingDayTimezone());
        snap.put("simulationLabel", PaperTradingSupport.SIMULATION_LABEL);
        try {
            return objectMapper.writeValueAsString(snap);
        } catch (JacksonException ex) {
            return "{}";
        }
    }

    private record EntryPrecheckContext(
        UUID portfolioUuid,
        UUID strategyVersionUuid,
        UUID instrumentUuid,
        BigDecimal sessionLeverage,
        PaperOrderResponse existingReplay
    ) {
    }
}
