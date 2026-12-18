package com.algoforge.service.execution.paper;

import com.algoforge.common.api.PagedData;
import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.exception.DuplicateResourceException;
import com.algoforge.common.exception.ResourceNotFoundException;
import com.algoforge.common.mapping.MappingSupport;
import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.entity.ExchangeContractSpecEntity;
import com.algoforge.entity.InstrumentEntity;
import com.algoforge.entity.OutboxEventEntity;
import com.algoforge.entity.PaperOrderEntity;
import com.algoforge.entity.PaperPositionEntity;
import com.algoforge.entity.PaperTradingSessionEntity;
import com.algoforge.entity.PortfolioEntity;
import com.algoforge.enums.AccountScope;
import com.algoforge.enums.AuditActorType;
import com.algoforge.enums.EmergencyStopScope;
import com.algoforge.enums.OrderIntent;
import com.algoforge.enums.OrderStatus;
import com.algoforge.enums.OrderType;
import com.algoforge.enums.OutboxPublishStatus;
import com.algoforge.enums.PaperSessionStatus;
import com.algoforge.enums.PositionStatus;
import com.algoforge.enums.SecurityEventOutcome;
import com.algoforge.enums.SecurityEventSeverity;
import com.algoforge.enums.TradeSide;
import com.algoforge.repository.EmergencyStopEventRepository;
import com.algoforge.repository.ExchangeContractSpecRepository;
import com.algoforge.repository.InstrumentRepository;
import com.algoforge.repository.OutboxEventRepository;
import com.algoforge.repository.PaperOrderRepository;
import com.algoforge.repository.PaperPositionRepository;
import com.algoforge.repository.PaperTradingSessionRepository;
import com.algoforge.repository.PortfolioRepository;
import com.algoforge.service.audit.SecurityAuditService;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.CancelPaperOrderRequest;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.MarkPaperOrderAmbiguousRequest;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.PaperOrderResponse;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.SubmitPaperEntryRequest;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.SubmitPaperExitRequest;
import com.algoforge.service.notification.NotificationService;
import com.algoforge.service.notification.dto.NotificationDtos.CreateNotificationCommand;
import com.algoforge.service.risk.ContractSpecificationValidator;
import com.algoforge.service.risk.PortfolioRiskManager;
import com.algoforge.service.risk.dto.RiskDtos.ReleaseRiskReservationRequest;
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
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manages simulated paper order creation, central risk-reservation enforcement, order
 * acknowledgement, cancellation, expiry, ambiguous/UNKNOWN recovery locks, and bounded queries.
 */
@Service
public class PaperOrderService {

    static final String RECOVERY_AGGREGATE = "PAPER_ORDER_RECOVERY";
    static final String RECOVERY_EVENT = "UNKNOWN_AMBIGUOUS_EXECUTION";

    private final PortfolioRepository portfolioRepository;
    private final PaperTradingSessionRepository sessionRepository;
    private final PaperOrderRepository paperOrderRepository;
    private final PaperPositionRepository paperPositionRepository;
    private final InstrumentRepository instrumentRepository;
    private final OutboxEventRepository outboxEventRepository;
    private final EmergencyStopEventRepository emergencyStopRepository;
    private final ExchangeContractSpecRepository contractSpecRepository;
    private final PortfolioRiskManager portfolioRiskManager;
    private final PaperMarketDataHealthService marketDataHealthService;
    private final PaperOperationalReconciliationService reconciliationService;
    private final SecurityAuditService securityAuditService;
    private final NotificationService notificationService;
    private final Clock utcClock;
    private final long maxMarketDataAgeSeconds;

    public PaperOrderService(
        PortfolioRepository portfolioRepository,
        PaperTradingSessionRepository sessionRepository,
        PaperOrderRepository paperOrderRepository,
        PaperPositionRepository paperPositionRepository,
        InstrumentRepository instrumentRepository,
        OutboxEventRepository outboxEventRepository,
        EmergencyStopEventRepository emergencyStopRepository,
        ExchangeContractSpecRepository contractSpecRepository,
        PortfolioRiskManager portfolioRiskManager,
        PaperMarketDataHealthService marketDataHealthService,
        PaperOperationalReconciliationService reconciliationService,
        SecurityAuditService securityAuditService,
        NotificationService notificationService,
        Clock utcClock,
        @Value("${algoforge.paper.max-market-data-age-seconds:60}") long maxMarketDataAgeSeconds
    ) {
        this.portfolioRepository = portfolioRepository;
        this.sessionRepository = sessionRepository;
        this.paperOrderRepository = paperOrderRepository;
        this.paperPositionRepository = paperPositionRepository;
        this.instrumentRepository = instrumentRepository;
        this.outboxEventRepository = outboxEventRepository;
        this.emergencyStopRepository = emergencyStopRepository;
        this.contractSpecRepository = contractSpecRepository;
        this.portfolioRiskManager = portfolioRiskManager;
        this.marketDataHealthService = marketDataHealthService;
        this.reconciliationService = reconciliationService;
        this.securityAuditService = securityAuditService;
        this.notificationService = notificationService;
        this.utcClock = utcClock;
        this.maxMarketDataAgeSeconds = maxMarketDataAgeSeconds > 0 ? maxMarketDataAgeSeconds : 60L;
    }

    /**
     * Persists a simulated entry order strictly after {@link PortfolioRiskManager} approval and
     * active risk-reservation verification.
     */
    @Transactional
    @PreAuthorize("hasAuthority('PAPER_TRADE_EXECUTE')")
    public PaperOrderResponse createApprovedEntryOrder(
        SubmitPaperEntryRequest request,
        RiskEvaluationDecision riskDecision,
        Long actorUserId,
        String sourceIp,
        String correlationId
    ) {
        Instant nowUtc = utcClock.instant();
        String corrId = PaperTradingSupport.resolveCorrelationId(correlationId);
        UUID sessionUuid = MappingSupport.parseUuid(request.sessionUuid(), "sessionUuid");
        UUID instrumentUuid = MappingSupport.parseUuid(request.instrumentUuid(), "instrumentUuid");

        // Canonical lock order: Portfolio -> Session -> EmergencyStop -> Order -> Position -> Outbox -> MarketDataHealth
        PortfolioEntity portfolio;
        if (riskDecision != null && riskDecision.portfolioUuid() != null && !riskDecision.portfolioUuid().isBlank()) {
            UUID decisionPortfolioUuid = MappingSupport.parseUuid(riskDecision.portfolioUuid(), "riskDecision.portfolioUuid");
            portfolio = portfolioRepository.findByExternalUuidForUpdate(decisionPortfolioUuid)
                .orElseThrow(() -> new ResourceNotFoundException("Paper portfolio was not found."));
        } else {
            Long portId = sessionRepository.findPortfolioIdByExternalUuid(sessionUuid)
                .orElseThrow(() -> new ResourceNotFoundException("Paper trading session was not found."));
            portfolio = portfolioRepository.findByIdForUpdate(portId)
                .orElseThrow(() -> new ResourceNotFoundException("Paper portfolio was not found."));
        }
        PaperTradingSessionEntity session = sessionRepository.findByExternalUuidForUpdate(sessionUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Paper trading session was not found."));
        if (!session.getPortfolio().getId().equals(portfolio.getId())) {
            throw new BusinessRuleViolationException(
                "SESSION_PORTFOLIO_MISMATCH",
                "Paper session does not belong to risk-evaluated portfolio."
            );
        }

        PaperTradingSupport.enforcePortfolioOwner(portfolio, actorUserId, "Only the owner may create paper orders.");
        if (portfolio.getAccountScope() != AccountScope.PAPER) {
            throw new BusinessRuleViolationException("PAPER_SCOPE_REQUIRED", "Paper orders cannot target LIVE portfolios.");
        }
        if (!Boolean.TRUE.equals(portfolio.getIsActive())) {
            throw new BusinessRuleViolationException("PORTFOLIO_INACTIVE", "Cannot submit paper entry orders on a disabled portfolio.");
        }
        if (session.getSessionStatus() != PaperSessionStatus.RUNNING) {
            throw new BusinessRuleViolationException(
                "PAPER_SESSION_NOT_RUNNING",
                "Cannot submit paper entry orders when session status is " + session.getSessionStatus() + "."
            );
        }
        PaperTradingSupport.enforceStrategyEligibleForPaper(session.getStrategyVersion(), actorUserId);

        // Prevent TOCTOU emergency stop activation between risk evaluation and order creation
        if (emergencyStopRepository.existsByPortfolio_IdAndIsActiveTrue(portfolio.getId())
            || emergencyStopRepository.existsByIsActiveTrueAndScopeIn(
                List.of(EmergencyStopScope.GLOBAL, EmergencyStopScope.PAPER_ONLY))) {
            throw new BusinessRuleViolationException(
                "EMERGENCY_LOCK_ACTIVE",
                "Cannot submit paper entry orders while an active emergency stop holds."
            );
        }

        // Authoritative reconciliation discrepancy gate under portfolio FOR UPDATE
        reconciliationService.assertPortfolioNotBlockedAuthoritative(portfolio.getId());

        InstrumentEntity instrument = instrumentRepository.findByExternalUuid(instrumentUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Instrument was not found."));
        PaperTradingSupport.enforcePaperInstrument(instrument);

        String cleanIdemp = request.idempotencyKey().trim();
        var existingOpt = paperOrderRepository.findByIdempotencyKeyForUpdate(cleanIdemp);
        if (existingOpt.isPresent()) {
            PaperOrderEntity existing = existingOpt.get();
            boolean pendingUnknown = isAmbiguousUnknown(existing.getId());
            if (pendingUnknown) {
                throw new BusinessRuleViolationException(
                    "UNKNOWN_ORDER_REQUIRES_RECONCILIATION",
                    "Existing order with idempotencyKey '" + cleanIdemp + "' is in UNKNOWN state and must be reconciled before retry."
                );
            }
            if (existing.getPaperTradingSession().getId().equals(session.getId())
                && existing.getInstrument().getId().equals(instrument.getId())
                && existing.getDirection() == request.direction()
                && existing.getQuantity().compareTo(request.quantity()) == 0) {
                return PaperTradingSupport.toOrderResponse(existing, false);
            }
            throw new DuplicateResourceException("DUPLICATE_PAPER_ORDER_IDEMPOTENCY", "Idempotency key already used with different payload.");
        }

        // Prevent bypass of PortfolioRiskManager
        if (riskDecision == null || !riskDecision.allowed()) {
            throw new BusinessRuleViolationException(
                "RISK_GATE_REJECTED",
                "Entry order rejected because central risk evaluation was not approved."
            );
        }
        portfolioRiskManager.assertDecisionPermitsEntry(
            portfolio, session.getStrategyVersion(), instrument, cleanIdemp
        );

        // Shared authoritative contract metadata and order precision enforcement at execution boundary
        if (request.contractSpecUuid() == null || request.contractSpecUuid().isBlank()) {
            throw new BusinessRuleViolationException(
                "CONTRACT_SPEC_UNVERIFIED",
                "Verified exchange contract specification UUID is required for paper entry order creation."
            );
        }
        UUID specUuid = MappingSupport.parseUuid(request.contractSpecUuid(), "contractSpecUuid");
        ExchangeContractSpecEntity spec = contractSpecRepository.findByExternalUuid(specUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Exchange contract spec was not found."));
        ContractSpecificationValidator.validateAuthoritativeMetadata(spec, instrument, portfolio.getReportingCurrency(), nowUtc);
        if (!Boolean.TRUE.equals(spec.getSpecVerified())) {
            throw new BusinessRuleViolationException(
                "CONTRACT_SPEC_UNVERIFIED",
                "Exchange contract specification must be verified for paper entry execution."
            );
        }
        ContractSpecificationValidator.validateOrderPrecision(
            spec, request.requestedPrice(), request.stopLossPrice(), request.quantity(), true
        );

        // Authoritative observation & locked market-data health / runtime confirmation gate (leaf lock)
        PaperTradingSupport.validateMarketObservation(
            request.marketObservation(), nowUtc, maxMarketDataAgeSeconds, null
        );
        marketDataHealthService.assertHealthyForEntryAuthoritative(instrument);

        BigDecimal qty = MappingSupport.requireScaleAtMost(request.quantity(), 12, "quantity");
        BigDecimal reqPrice = MappingSupport.requireScaleAtMost(request.requestedPrice(), 8, "requestedPrice");

        PaperOrderEntity order = new PaperOrderEntity();
        order.setExternalUuid(UuidV7Generator.generate());
        order.setPaperTradingSession(session);
        order.setInstrument(instrument);
        order.setClientOrderId("PO-" + UuidV7Generator.generate().toString().replace("-", "").substring(0, 24));
        order.setIdempotencyKey(cleanIdemp);
        order.setCorrelationId(corrId);
        order.setDirection(request.direction());
        order.setIntent(OrderIntent.ENTRY);
        order.setOrderType(request.orderType());
        order.setQuantity(qty.setScale(12, RoundingMode.UNNECESSARY));
        order.setFilledQuantity(PaperTradingSupport.ZERO_12);
        order.setRemainingQuantity(qty.setScale(12, RoundingMode.UNNECESSARY));
        order.setRequestedPrice(reqPrice.setScale(8, RoundingMode.UNNECESSARY));
        order.setStatus(OrderStatus.CREATED);
        PaperOrderEntity saved = paperOrderRepository.saveAndFlush(order);

        // Immediately advance CREATED -> SUBMITTED cleanly
        PaperTradingSupport.validateOrderTransition(saved.getStatus(), OrderStatus.SUBMITTED);
        saved.setStatus(OrderStatus.SUBMITTED);
        saved = paperOrderRepository.saveAndFlush(saved);

        securityAuditService.recordSecurityAndAudit(
            portfolio.getUser(), AuditActorType.JAVA_EXECUTION, null,
            "PAPER_ORDER_SUBMITTED", SecurityEventSeverity.INFO, SecurityEventOutcome.SUCCESS,
            "PAPER_ORDER", saved.getExternalUuid().toString(),
            "Created & submitted simulated " + saved.getOrderType() + " " + saved.getDirection() + " order for " + instrument.getSymbol(),
            null,
            Map.of(
                "orderUuid", saved.getExternalUuid().toString(),
                "status", saved.getStatus().name(),
                "quantity", saved.getQuantity().toPlainString(),
                "requestedPrice", saved.getRequestedPrice().toPlainString(),
                "simulation", true
            ),
            sourceIp, corrId
        );
        return PaperTradingSupport.toOrderResponse(saved, false);
    }

    @Transactional
    @PreAuthorize("hasAuthority('PAPER_TRADE_EXECUTE')")
    public PaperOrderResponse createExitOrder(
        SubmitPaperExitRequest request,
        Long actorUserId,
        String sourceIp,
        String correlationId
    ) {
        String corrId = PaperTradingSupport.resolveCorrelationId(correlationId);
        UUID posUuid = MappingSupport.parseUuid(request.positionUuid(), "positionUuid");
        // Canonical lock order: Portfolio -> Session -> Order -> Position
        Long portfolioId = paperPositionRepository.findPortfolioIdByExternalUuid(posUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Paper position was not found."));
        Long sessionId = paperPositionRepository.findSessionIdByExternalUuid(posUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Paper position was not found."));
        PortfolioEntity portfolio = portfolioRepository.findByIdForUpdate(portfolioId)
            .orElseThrow(() -> new ResourceNotFoundException("Portfolio was not found."));
        sessionRepository.findByIdForUpdate(sessionId)
            .orElseThrow(() -> new ResourceNotFoundException("Paper trading session was not found."));

        PaperTradingSupport.enforcePortfolioOwner(portfolio, actorUserId, "Only the owner may exit paper positions.");
        if (portfolio.getAccountScope() != AccountScope.PAPER) {
            throw new BusinessRuleViolationException("PAPER_SCOPE_REQUIRED", "Exit targets a non-PAPER portfolio.");
        }

        String cleanIdemp = request.idempotencyKey().trim();
        var existingOpt = paperOrderRepository.findByIdempotencyKeyForUpdate(cleanIdemp);
        if (existingOpt.isPresent()) {
            return PaperTradingSupport.toOrderResponse(existingOpt.get(), isAmbiguousUnknown(existingOpt.get().getId()));
        }

        PaperPositionEntity position = paperPositionRepository.findByExternalUuidForUpdate(posUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Paper position was not found."));
        if (position.getStatus() != PositionStatus.OPEN) {
            throw new BusinessRuleViolationException("POSITION_NOT_OPEN", "Only OPEN paper positions can be exited.");
        }

        BigDecimal qty = MappingSupport.requireScaleAtMost(request.quantity(), 12, "quantity");
        if (qty.compareTo(position.getQuantity()) > 0) {
            throw new BusinessRuleViolationException("EXIT_QTY_EXCEEDS_POSITION", "Exit quantity exceeds open position quantity.");
        }

        TradeSide exitSide = position.getDirection() == TradeSide.LONG ? TradeSide.SHORT : TradeSide.LONG;
        BigDecimal reqPrice = MappingSupport.requireScaleAtMost(request.requestedPrice(), 8, "requestedPrice");

        PaperOrderEntity order = new PaperOrderEntity();
        order.setExternalUuid(UuidV7Generator.generate());
        order.setPaperTradingSession(position.getPaperTradingSession());
        order.setPaperPosition(position);
        order.setInstrument(position.getInstrument());
        order.setClientOrderId("PX-" + UuidV7Generator.generate().toString().replace("-", "").substring(0, 24));
        order.setIdempotencyKey(cleanIdemp);
        order.setCorrelationId(corrId);
        order.setDirection(exitSide);
        order.setIntent(OrderIntent.EXIT);
        order.setOrderType(request.orderType());
        order.setQuantity(qty.setScale(12, RoundingMode.UNNECESSARY));
        order.setFilledQuantity(PaperTradingSupport.ZERO_12);
        order.setRemainingQuantity(qty.setScale(12, RoundingMode.UNNECESSARY));
        order.setRequestedPrice(reqPrice.setScale(8, RoundingMode.UNNECESSARY));
        order.setStatus(OrderStatus.SUBMITTED);
        PaperOrderEntity saved = paperOrderRepository.saveAndFlush(order);

        securityAuditService.recordSecurityAndAudit(
            portfolio.getUser(), AuditActorType.JAVA_EXECUTION, null,
            "PAPER_EXIT_ORDER_SUBMITTED", SecurityEventSeverity.INFO, SecurityEventOutcome.SUCCESS,
            "PAPER_ORDER", saved.getExternalUuid().toString(),
            "Submitted simulated paper exit order for position " + position.getExternalUuid(),
            null, Map.of("quantity", qty.toPlainString(), "direction", exitSide.name()),
            sourceIp, corrId
        );
        return PaperTradingSupport.toOrderResponse(saved, false);
    }

    @Transactional
    @PreAuthorize("hasAuthority('PAPER_TRADE_EXECUTE')")
    public PaperOrderResponse acknowledgeOrder(UUID orderUuid, Long actorUserId, String sourceIp, String correlationId) {
        PortfolioEntity portfolio = lockPortfolioAndSessionForOrder(orderUuid);
        PaperOrderEntity order = paperOrderRepository.findByExternalUuidForUpdate(orderUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Paper order was not found."));
        PaperTradingSupport.enforcePortfolioOwner(portfolio, actorUserId, "Only the owner may acknowledge paper orders.");
        enforceNotAmbiguous(order);

        OrderStatus prev = order.getStatus();
        PaperTradingSupport.validateOrderTransition(prev, OrderStatus.ACKNOWLEDGED);
        order.setStatus(OrderStatus.ACKNOWLEDGED);
        PaperOrderEntity saved = paperOrderRepository.saveAndFlush(order);

        securityAuditService.recordSecurityAndAudit(
            portfolio.getUser(), AuditActorType.JAVA_EXECUTION, null,
            "PAPER_ORDER_ACKNOWLEDGED", SecurityEventSeverity.INFO, SecurityEventOutcome.SUCCESS,
            "PAPER_ORDER", saved.getExternalUuid().toString(),
            "Simulator acknowledged paper order (" + prev + " -> ACKNOWLEDGED)",
            Map.of("status", prev.name()), Map.of("status", "ACKNOWLEDGED"),
            sourceIp, PaperTradingSupport.resolveCorrelationId(correlationId)
        );
        return PaperTradingSupport.toOrderResponse(saved, false);
    }

    @Transactional
    @PreAuthorize("hasAuthority('PAPER_TRADE_EXECUTE')")
    public PaperOrderResponse cancelOrder(
        UUID orderUuid,
        CancelPaperOrderRequest request,
        Long actorUserId,
        Collection<? extends GrantedAuthority> authorities,
        String sourceIp,
        String correlationId
    ) {
        String corrId = PaperTradingSupport.resolveCorrelationId(correlationId);
        // Canonical lock order: Portfolio -> Session -> Order -> Outbox
        PortfolioEntity portfolio = lockPortfolioAndSessionForOrder(orderUuid);
        PaperOrderEntity order = paperOrderRepository.findByExternalUuidForUpdate(orderUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Paper order was not found."));
        PaperTradingSupport.enforcePortfolioOwner(portfolio, actorUserId, "Only the owner may cancel paper orders.");

        OrderStatus prev = order.getStatus();
        PaperTradingSupport.validateOrderTransition(prev, OrderStatus.CANCELLED);
        order.setStatus(OrderStatus.CANCELLED);
        order.setRejectionReason(PaperTradingSupport.truncate("CANCELLED: " + request.reason().trim(), 255));
        PaperOrderEntity saved = paperOrderRepository.saveAndFlush(order);

        if (saved.getIntent() == OrderIntent.ENTRY) {
            releaseReservationIfPresent(portfolio, saved.getIdempotencyKey(), request.reason().trim(), actorUserId, authorities, sourceIp, corrId);
        }

        securityAuditService.recordSecurityAndAudit(
            portfolio.getUser(), AuditActorType.USER, null,
            "PAPER_ORDER_CANCELLED", SecurityEventSeverity.INFO, SecurityEventOutcome.SUCCESS,
            "PAPER_ORDER", saved.getExternalUuid().toString(),
            "Cancelled paper order: " + request.reason().trim(),
            Map.of("status", prev.name()), Map.of("status", "CANCELLED"),
            sourceIp, corrId
        );
        return PaperTradingSupport.toOrderResponse(saved, isAmbiguousUnknown(saved.getId()));
    }

    @Transactional
    @PreAuthorize("hasAuthority('PAPER_TRADE_EXECUTE')")
    public PaperOrderResponse markOrderAmbiguousUnknown(
        UUID orderUuid,
        MarkPaperOrderAmbiguousRequest request,
        Long actorUserId,
        String sourceIp,
        String correlationId
    ) {
        String corrId = PaperTradingSupport.resolveCorrelationId(correlationId);
        // Canonical lock order: Portfolio -> Session -> Order -> Outbox
        PortfolioEntity portfolio = lockPortfolioAndSessionForOrder(orderUuid);
        PaperOrderEntity order = paperOrderRepository.findByExternalUuidForUpdate(orderUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Paper order was not found."));
        PaperTradingSupport.enforcePortfolioOwner(portfolio, actorUserId, "Only the owner may flag ambiguous orders.");

        if (!PaperTradingSupport.OPEN_ORDER_STATUSES.contains(order.getStatus())) {
            throw new BusinessRuleViolationException("ORDER_NOT_OPEN", "Terminal orders cannot become ambiguous/UNKNOWN.");
        }
        String recKey = "paper-unknown:" + order.getId();
        if (outboxEventRepository.findByIdempotencyKeyForUpdate(recKey).isEmpty()) {
            OutboxEventEntity rec = new OutboxEventEntity();
            rec.setAggregateType(RECOVERY_AGGREGATE);
            rec.setAggregateId(order.getId());
            rec.setEventType(RECOVERY_EVENT);
            rec.setIdempotencyKey(recKey);
            rec.setCorrelationId(corrId);
            rec.setPayloadJson("{\"reason\":\"AMBIGUOUS_INTERRUPTED_EXECUTION\"}");
            rec.setPublishStatus(OutboxPublishStatus.PENDING);
            rec.setRetryCount((byte) 0);
            outboxEventRepository.saveAndFlush(rec);
        }
        order.setRejectionReason(PaperTradingSupport.truncate("UNKNOWN_PENDING_RECONCILIATION: " + request.reason().trim(), 255));
        PaperOrderEntity saved = paperOrderRepository.saveAndFlush(order);

        securityAuditService.recordSecurityAndAudit(
            portfolio.getUser(), AuditActorType.RISK_ENGINE, null,
            "PAPER_ORDER_MARKED_UNKNOWN", SecurityEventSeverity.WARNING, SecurityEventOutcome.BLOCKED,
            "PAPER_ORDER", saved.getExternalUuid().toString(),
            "Flagged interrupted paper order as UNKNOWN pending reconciliation: " + request.reason().trim(),
            null, Map.of("status", saved.getStatus().name(), "unknownRecoveryPending", true),
            sourceIp, corrId
        );

        notificationService.createNotification(new CreateNotificationCommand(
            portfolio.getUser().getId(),
            "PAPER_ORDER_UNKNOWN",
            null,
            "PAPER",
            null,
            null,
            null,
            Map.of(
                "portfolioUuid", portfolio.getExternalUuid().toString(),
                "sessionUuid", saved.getPaperTradingSession().getExternalUuid().toString(),
                "paperOrderUuid", saved.getExternalUuid().toString(),
                "symbol", saved.getInstrument().getSymbol(),
                "status", saved.getStatus().name(),
                "reason", PaperTradingSupport.truncate(request.reason().trim(), 200)
            ),
            "paper-order-unknown:" + saved.getExternalUuid(),
            corrId,
            null,
            null,
            saved.getPaperTradingSession().getExternalUuid(),
            saved.getExternalUuid(),
            null
        ));
        return PaperTradingSupport.toOrderResponse(saved, true);
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('PAPER_READ')")
    public PaperOrderResponse getOrder(UUID orderUuid, Long actorUserId, boolean canAuditRead) {
        PaperOrderEntity order = paperOrderRepository.findByExternalUuid(orderUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Paper order was not found."));
        PaperTradingSupport.enforcePortfolioReadable(
            order.getPaperTradingSession().getPortfolio(), actorUserId, canAuditRead,
            "You do not have permission to view this paper order."
        );
        return PaperTradingSupport.toOrderResponse(order, isAmbiguousUnknown(order.getId()));
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('PAPER_READ')")
    public PagedData<PaperOrderResponse> listOrders(
        UUID portfolioUuid,
        boolean openOnly,
        Long actorUserId,
        boolean canAuditRead,
        Pageable pageable
    ) {
        PortfolioEntity portfolio = portfolioRepository.findByExternalUuid(portfolioUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Portfolio was not found."));
        if (portfolio.getAccountScope() != AccountScope.PAPER) {
            throw new BusinessRuleViolationException("PAPER_SCOPE_REQUIRED", "Only PAPER portfolios have paper orders.");
        }
        PaperTradingSupport.enforcePortfolioReadable(
            portfolio, actorUserId, canAuditRead, "You do not have permission to list these paper orders."
        );
        Page<PaperOrderEntity> page = openOnly
            ? paperOrderRepository.findByPaperTradingSession_Portfolio_IdAndStatusInOrderByCreatedAtUtcDescIdDesc(
                portfolio.getId(), PaperTradingSupport.OPEN_ORDER_STATUSES, pageable)
            : paperOrderRepository.findByPaperTradingSession_Portfolio_IdOrderByCreatedAtUtcDescIdDesc(
                portfolio.getId(), pageable);
        return PagedData.fromPage(page, o -> PaperTradingSupport.toOrderResponse(o, isAmbiguousUnknown(o.getId())));
    }

    boolean isAmbiguousUnknown(Long paperOrderId) {
        return outboxEventRepository.findByIdempotencyKey("paper-unknown:" + paperOrderId)
            .map(o -> o.getPublishStatus() == OutboxPublishStatus.PENDING)
            .orElse(false);
    }

    void enforceNotAmbiguous(PaperOrderEntity order) {
        if (isAmbiguousUnknown(order.getId())) {
            throw new BusinessRuleViolationException(
                "UNKNOWN_ORDER_REQUIRES_RECONCILIATION",
                "Order " + order.getExternalUuid() + " is in UNKNOWN state and must be reconciled before execution or retry."
            );
        }
    }

    private PortfolioEntity lockPortfolioAndSessionForOrder(UUID orderUuid) {
        Long portfolioId = paperOrderRepository.findPortfolioIdByExternalUuid(orderUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Paper order was not found."));
        Long sessionId = paperOrderRepository.findSessionIdByExternalUuid(orderUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Paper order was not found."));
        PortfolioEntity portfolio = portfolioRepository.findByIdForUpdate(portfolioId)
            .orElseThrow(() -> new ResourceNotFoundException("Portfolio was not found."));
        sessionRepository.findByIdForUpdate(sessionId)
            .orElseThrow(() -> new ResourceNotFoundException("Paper trading session was not found."));
        return portfolio;
    }

    void releaseReservationIfPresent(
        PortfolioEntity portfolio,
        String orderIdempKey,
        String reason,
        Long actorUserId,
        Collection<? extends GrantedAuthority> authorities,
        String sourceIp,
        String corrId
    ) {
        String key = "risk-res:" + portfolio.getId() + ":" + orderIdempKey;
        var resOpt = outboxEventRepository.findByIdempotencyKeyForUpdate(key);
        if (resOpt.isPresent() && resOpt.get().getPublishStatus() == OutboxPublishStatus.PENDING) {
            portfolioRiskManager.releaseReservationForLockedPortfolio(
                portfolio,
                new ReleaseRiskReservationRequest(portfolio.getExternalUuid().toString(), orderIdempKey, reason),
                actorUserId, authorities, sourceIp, corrId
            );
        }
    }
}
