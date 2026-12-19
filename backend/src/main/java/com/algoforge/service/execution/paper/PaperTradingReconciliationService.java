package com.algoforge.service.execution.paper;

import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.exception.ResourceNotFoundException;
import com.algoforge.common.mapping.MappingSupport;
import com.algoforge.entity.OutboxEventEntity;
import com.algoforge.entity.PaperOrderEntity;
import com.algoforge.entity.PaperOrderFillEntity;
import com.algoforge.entity.PaperPositionEntity;
import com.algoforge.entity.PaperTransactionEntity;
import com.algoforge.entity.PortfolioEntity;
import com.algoforge.entity.PortfolioTransactionEntity;
import com.algoforge.entity.UserEntity;
import com.algoforge.enums.AccountScope;
import com.algoforge.enums.AuditActorType;
import com.algoforge.enums.OrderIntent;
import com.algoforge.enums.OrderStatus;
import com.algoforge.enums.OutboxPublishStatus;
import com.algoforge.enums.PaperTransactionType;
import com.algoforge.enums.PortfolioTransactionEntryType;
import com.algoforge.enums.SecurityEventOutcome;
import com.algoforge.enums.SecurityEventSeverity;
import com.algoforge.repository.OutboxEventRepository;
import com.algoforge.repository.PaperOrderFillRepository;
import com.algoforge.repository.PaperOrderRepository;
import com.algoforge.repository.PaperPositionRepository;
import com.algoforge.repository.PaperTradingSessionRepository;
import com.algoforge.repository.PaperTransactionRepository;
import com.algoforge.repository.PortfolioRepository;
import com.algoforge.repository.PortfolioTransactionRepository;
import com.algoforge.service.audit.SecurityAuditService;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.PaperOrderResponse;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.PaperReconciliationReportResponse;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.RecoverPaperOrderRequest;
import com.algoforge.service.risk.PortfolioRiskManager;
import com.algoforge.service.risk.dto.RiskDtos.ReleaseRiskReservationRequest;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.hibernate.Hibernate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Non-mutating paper trading &amp; dual-ledger reconciliation service plus safe recovery for
 * orders flagged in ambiguous/UNKNOWN state pending verification against persisted fills.
 */
@Service
public class PaperTradingReconciliationService {

    private static final BigDecimal AVG_PRICE_TOLERANCE = new BigDecimal("0.00010000");

    private final PortfolioRepository portfolioRepository;
    private final PaperTradingSessionRepository sessionRepository;
    private final PaperOrderRepository paperOrderRepository;
    private final PaperOrderFillRepository fillRepository;
    private final PaperPositionRepository paperPositionRepository;
    private final PaperTransactionRepository paperTransactionRepository;
    private final PortfolioTransactionRepository portfolioTransactionRepository;
    private final OutboxEventRepository outboxEventRepository;
    private final PortfolioRiskManager portfolioRiskManager;
    private final SecurityAuditService securityAuditService;
    private final TransactionTemplate readOnlyTxTemplate;
    private final Clock utcClock;

    public PaperTradingReconciliationService(
        PortfolioRepository portfolioRepository,
        PaperTradingSessionRepository sessionRepository,
        PaperOrderRepository paperOrderRepository,
        PaperOrderFillRepository fillRepository,
        PaperPositionRepository paperPositionRepository,
        PaperTransactionRepository paperTransactionRepository,
        PortfolioTransactionRepository portfolioTransactionRepository,
        OutboxEventRepository outboxEventRepository,
        PortfolioRiskManager portfolioRiskManager,
        SecurityAuditService securityAuditService,
        PlatformTransactionManager transactionManager,
        Clock utcClock
    ) {
        this.portfolioRepository = portfolioRepository;
        this.sessionRepository = sessionRepository;
        this.paperOrderRepository = paperOrderRepository;
        this.fillRepository = fillRepository;
        this.paperPositionRepository = paperPositionRepository;
        this.paperTransactionRepository = paperTransactionRepository;
        this.portfolioTransactionRepository = portfolioTransactionRepository;
        this.outboxEventRepository = outboxEventRepository;
        this.portfolioRiskManager = portfolioRiskManager;
        this.securityAuditService = securityAuditService;
        this.readOnlyTxTemplate = new TransactionTemplate(transactionManager);
        this.readOnlyTxTemplate.setReadOnly(true);
        this.utcClock = utcClock;
    }

    /**
     * Executes a strictly read-only, non-mutating reconciliation across {@code paper_orders},
     * {@code paper_order_fills}, {@code paper_positions}, {@code paper_transactions},
     * {@code portfolio_transactions}, and {@code outbox_events} recovery/risk reservations,
     * followed by an append-only audit entry in {@code audit_logs}.
     */
    @PreAuthorize("hasAuthority('PAPER_READ')")
    public PaperReconciliationReportResponse reconcilePortfolio(
        UUID portfolioUuid,
        String rawCurrency,
        Long actorUserId,
        boolean canAuditRead,
        String sourceIp,
        String correlationId
    ) {
        ReconcileSnapshot snap = readOnlyTxTemplate.execute(status -> computeReconcileSnapshot(
            portfolioUuid, rawCurrency, actorUserId, canAuditRead
        ));
        PaperReconciliationReportResponse report = snap.report();
        boolean balanced = report.balanced();
        securityAuditService.recordSecurityAndAudit(
            snap.portfolioOwner(), AuditActorType.JAVA_EXECUTION, null,
            "PAPER_RECONCILIATION_RUN",
            balanced ? SecurityEventSeverity.INFO : SecurityEventSeverity.WARNING,
            balanced ? SecurityEventOutcome.SUCCESS : SecurityEventOutcome.FAILURE,
            "PORTFOLIO", report.portfolioUuid(),
            "Completed non-mutating paper reconciliation for " + report.currency() + ": balanced=" + balanced,
            null,
            Map.of(
                "checkedOrders", report.checkedOrdersCount(),
                "checkedPositions", report.checkedPositionsCount(),
                "checkedPaperTx", report.checkedPaperTxCount(),
                "ambiguousOrders", report.ambiguousOrdersCount(),
                "discrepancyCount", report.discrepancyNotes().size()
            ),
            sourceIp, PaperTradingSupport.resolveCorrelationId(correlationId)
        );
        return report;
    }

    /**
     * Read-only internal helper for Phase 16.4.3.7 strategy qualification evidence collection.
     * Enforces participation in the caller's active REPEATABLE_READ transaction and same DB connection.
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ, propagation = Propagation.MANDATORY)
    public PaperReconciliationReportResponse computeReadOnlyReconciliationForQualification(UUID portfolioUuid) {
        return computeReconcileSnapshot(portfolioUuid, null, 0L, true, true).report();
    }

    @Transactional(readOnly = true)
    PaperReconciliationReportResponse computeReadOnlySnapshotAuthorized(
        UUID portfolioUuid,
        String rawCurrency,
        Long actorUserId,
        boolean canAuditRead
    ) {
        return computeReconcileSnapshot(portfolioUuid, rawCurrency, actorUserId, canAuditRead, false).report();
    }

    private ReconcileSnapshot computeReconcileSnapshot(
        UUID portfolioUuid,
        String rawCurrency,
        Long actorUserId,
        boolean canAuditRead
    ) {
        return computeReconcileSnapshot(portfolioUuid, rawCurrency, actorUserId, canAuditRead, false);
    }

    private ReconcileSnapshot computeReconcileSnapshot(
        UUID portfolioUuid,
        String rawCurrency,
        Long actorUserId,
        boolean canAuditRead,
        boolean internalQualificationBypass
    ) {
        PortfolioEntity portfolio = portfolioRepository.findByExternalUuid(portfolioUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Paper portfolio was not found."));
        if (portfolio.getAccountScope() != AccountScope.PAPER) {
            throw new BusinessRuleViolationException("PAPER_SCOPE_REQUIRED", "Only PAPER portfolios can be reconciled here.");
        }
        if (!internalQualificationBypass) {
            PaperTradingSupport.enforcePortfolioReadable(
                portfolio, actorUserId, canAuditRead, "You do not have permission to reconcile this paper portfolio."
            );
        }
        UserEntity owner = portfolio.getUser();
        Hibernate.initialize(owner);
        String currency = PaperTradingSupport.resolveCurrency(rawCurrency, portfolio);
        Instant nowUtc = utcClock.instant();
        List<String> discrepancies = new ArrayList<>();

        long checkedOrders = 0L;
        int ambiguousOrders = 0;
        long afterOrderId = 0L;
        while (true) {
            Slice<PaperOrderEntity> orderSlice = paperOrderRepository
                .findByPaperTradingSession_Portfolio_IdAndIdGreaterThanOrderByIdAsc(
                    portfolio.getId(), afterOrderId, PageRequest.of(0, PaperTradingSupport.STREAM_BATCH)
                );
            List<PaperOrderEntity> orders = orderSlice.getContent();
            if (orders.isEmpty()) {
                break;
            }
            for (PaperOrderEntity order : orders) {
                checkedOrders++;
                ambiguousOrders += checkOrderConsistency(portfolio.getId(), order, discrepancies);
                afterOrderId = order.getId();
            }
            if (!orderSlice.hasNext()) {
                break;
            }
        }

        long checkedPositions = 0L;
        long afterPositionId = 0L;
        while (true) {
            Slice<PaperPositionEntity> posSlice = paperPositionRepository
                .findByPortfolio_IdAndIdGreaterThanOrderByIdAsc(
                    portfolio.getId(), afterPositionId, PageRequest.of(0, PaperTradingSupport.STREAM_BATCH)
                );
            List<PaperPositionEntity> positions = posSlice.getContent();
            if (positions.isEmpty()) {
                break;
            }
            for (PaperPositionEntity pos : positions) {
                checkedPositions++;
                BigDecimal expectedNet = pos.getRealizedGrossPnl()
                    .subtract(pos.getPostedFees())
                    .add(pos.getPostedFundingSigned())
                    .setScale(8, RoundingMode.HALF_UP);
                if (expectedNet.compareTo(pos.getNetPnlCumulative()) != 0) {
                    discrepancies.add("Position " + pos.getExternalUuid() + " netPnlCumulative ("
                        + pos.getNetPnlCumulative().toPlainString() + ") != expected (" + expectedNet.toPlainString() + ").");
                }
                afterPositionId = pos.getId();
            }
            if (!posSlice.hasNext()) {
                break;
            }
        }

        PaperTxTotals paperTotals = sumPaperTransactions(portfolio.getId(), currency);
        PortfolioTxTotals portfolioTotals = sumPortfolioTransactions(portfolio.getId(), currency);
        if (paperTotals.fees.compareTo(portfolioTotals.fees) != 0) {
            discrepancies.add("Dual-ledger FEE mismatch in " + currency + ": paper_transactions="
                + paperTotals.fees.toPlainString() + " vs portfolio_transactions=" + portfolioTotals.fees.toPlainString());
        }
        if (paperTotals.realizedGross.compareTo(portfolioTotals.realizedGross) != 0) {
            discrepancies.add("Dual-ledger REALIZED_GROSS_PNL mismatch in " + currency + ": paper_transactions="
                + paperTotals.realizedGross.toPlainString() + " vs portfolio_transactions="
                + portfolioTotals.realizedGross.toPlainString());
        }
        if (paperTotals.funding.compareTo(portfolioTotals.funding) != 0) {
            discrepancies.add("Dual-ledger FUNDING mismatch in " + currency + ": paper_transactions="
                + paperTotals.funding.toPlainString() + " vs portfolio_transactions=" + portfolioTotals.funding.toPlainString());
        }

        return new ReconcileSnapshot(
            owner,
            new PaperReconciliationReportResponse(
                portfolio.getExternalUuid().toString(),
                currency,
                discrepancies.isEmpty(),
                checkedOrders,
                checkedPositions,
                paperTotals.count,
                ambiguousOrders,
                List.copyOf(discrepancies),
                nowUtc
            )
        );
    }

    private record ReconcileSnapshot(UserEntity portfolioOwner, PaperReconciliationReportResponse report) {
    }

    /**
     * Reconciles an order flagged in UNKNOWN/ambiguous state solely from verified persisted fills,
     * repairs order fill counters/status if needed, releases reservation if terminal ENTRY, and
     * clears the pending UNKNOWN recovery lock.
     */
    @Transactional
    @PreAuthorize("hasAuthority('PAPER_TRADE_EXECUTE')")
    public PaperOrderResponse resolveAmbiguousOrder(
        UUID orderUuid,
        RecoverPaperOrderRequest request,
        Long actorUserId,
        Collection<? extends GrantedAuthority> authorities,
        String sourceIp,
        String correlationId
    ) {
        String corrId = PaperTradingSupport.resolveCorrelationId(correlationId);
        // Canonical lock order: Portfolio -> Session -> Order -> Outbox
        Long portfolioId = paperOrderRepository.findPortfolioIdByExternalUuid(orderUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Paper order was not found."));
        Long sessionId = paperOrderRepository.findSessionIdByExternalUuid(orderUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Paper order was not found."));
        PortfolioEntity portfolio = portfolioRepository.findByIdForUpdate(portfolioId)
            .orElseThrow(() -> new ResourceNotFoundException("Portfolio was not found."));
        sessionRepository.findByIdForUpdate(sessionId)
            .orElseThrow(() -> new ResourceNotFoundException("Paper trading session was not found."));
        PaperOrderEntity order = paperOrderRepository.findByExternalUuidForUpdate(orderUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Paper order was not found."));
        PaperTradingSupport.enforcePortfolioOwner(portfolio, actorUserId, "Only the owner may resolve ambiguous paper orders.");

        String recKey = "paper-unknown:" + order.getId();
        OutboxEventEntity recEvent = outboxEventRepository.findByIdempotencyKeyForUpdate(recKey)
            .orElseThrow(() -> new BusinessRuleViolationException(
                "ORDER_NOT_AMBIGUOUS", "Paper order is not flagged with a pending UNKNOWN recovery state."
            ));
        if (recEvent.getPublishStatus() != OutboxPublishStatus.PENDING) {
            throw new BusinessRuleViolationException(
                "ORDER_NOT_AMBIGUOUS", "Ambiguous UNKNOWN state for this paper order was already resolved."
            );
        }

        FillAggregate fills = aggregateOrderFills(order.getId());
        BigDecimal reconciledFilled = fills.totalQty.setScale(12, RoundingMode.UNNECESSARY);
        BigDecimal reconciledRemaining = order.getQuantity().subtract(reconciledFilled).setScale(12, RoundingMode.UNNECESSARY);
        if (reconciledRemaining.compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessRuleViolationException(
                "RECONCILIATION_OVERFILL_ANOMALY",
                "Persisted fills exceed order quantity; manual investigation required."
            );
        }

        order.setFilledQuantity(reconciledFilled);
        order.setRemainingQuantity(reconciledRemaining);
        if (reconciledFilled.compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal avgPrice = fills.totalNotional.divide(reconciledFilled, 8, RoundingMode.HALF_UP);
            order.setSimulatedAvgFillPrice(avgPrice);
            order.setStatus(reconciledRemaining.compareTo(BigDecimal.ZERO) == 0
                ? OrderStatus.FILLED
                : OrderStatus.PARTIALLY_FILLED);
        } else {
            if (order.getStatus() == OrderStatus.CREATED || order.getStatus() == OrderStatus.SUBMITTED) {
                order.setStatus(OrderStatus.ACKNOWLEDGED);
            }
        }
        order.setRejectionReason(PaperTradingSupport.truncate("RECONCILED_FROM_UNKNOWN: " + request.recoveryNote().trim(), 255));
        PaperOrderEntity saved = paperOrderRepository.saveAndFlush(order);

        recEvent.setPublishStatus(OutboxPublishStatus.PUBLISHED);
        recEvent.setPublishedAtUtc(utcClock.instant());
        outboxEventRepository.saveAndFlush(recEvent);

        if (saved.getIntent() == OrderIntent.ENTRY && saved.getStatus() == OrderStatus.FILLED) {
            String resKey = "risk-res:" + portfolio.getId() + ":" + saved.getIdempotencyKey();
            var resOpt = outboxEventRepository.findByIdempotencyKeyForUpdate(resKey);
            if (resOpt.isPresent() && resOpt.get().getPublishStatus() == OutboxPublishStatus.PENDING) {
                portfolioRiskManager.releaseReservationForLockedPortfolio(
                    portfolio,
                    new ReleaseRiskReservationRequest(
                        portfolio.getExternalUuid().toString(),
                        saved.getIdempotencyKey(),
                        "Released on UNKNOWN order reconciliation as FILLED"
                    ),
                    actorUserId, authorities, sourceIp, corrId
                );
            }
        }

        securityAuditService.recordSecurityAndAudit(
            portfolio.getUser(), AuditActorType.JAVA_EXECUTION, null,
            "PAPER_ORDER_UNKNOWN_RECOVERED", SecurityEventSeverity.INFO, SecurityEventOutcome.SUCCESS,
            "PAPER_ORDER", saved.getExternalUuid().toString(),
            "Resolved ambiguous UNKNOWN state using persisted fills (" + reconciledFilled.toPlainString() + " filled)",
            Map.of("unknownRecoveryPending", true),
            Map.of("status", saved.getStatus().name(), "filledQuantity", reconciledFilled.toPlainString(), "unknownRecoveryPending", false),
            sourceIp, corrId
        );
        return PaperTradingSupport.toOrderResponse(saved, false);
    }

    private int checkOrderConsistency(Long portfolioId, PaperOrderEntity order, List<String> discrepancies) {
        FillAggregate fills = aggregateOrderFills(order.getId());
        if (fills.totalQty.compareTo(order.getFilledQuantity()) != 0) {
            discrepancies.add("Order " + order.getExternalUuid() + " filledQuantity ("
                + order.getFilledQuantity().toPlainString() + ") != sum(fills) (" + fills.totalQty.toPlainString() + ").");
        }
        BigDecimal expectedRemaining = order.getQuantity().subtract(fills.totalQty);
        if (expectedRemaining.compareTo(order.getRemainingQuantity()) != 0) {
            discrepancies.add("Order " + order.getExternalUuid() + " remainingQuantity ("
                + order.getRemainingQuantity().toPlainString() + ") != quantity - sum(fills) (" + expectedRemaining.toPlainString() + ").");
        }
        if (fills.totalQty.compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal expectedAvg = fills.totalNotional.divide(fills.totalQty, 8, RoundingMode.HALF_UP);
            if (order.getSimulatedAvgFillPrice() == null
                || order.getSimulatedAvgFillPrice().subtract(expectedAvg).abs().compareTo(AVG_PRICE_TOLERANCE) > 0) {
                discrepancies.add("Order " + order.getExternalUuid() + " simulatedAvgFillPrice mismatch vs fills.");
            }
        }
        if (order.getStatus() == OrderStatus.FILLED && order.getRemainingQuantity().compareTo(BigDecimal.ZERO) != 0) {
            discrepancies.add("Order " + order.getExternalUuid() + " is FILLED with non-zero remainingQuantity.");
        }
        if (order.getStatus() == OrderStatus.PARTIALLY_FILLED
            && (order.getFilledQuantity().compareTo(BigDecimal.ZERO) <= 0 || order.getRemainingQuantity().compareTo(BigDecimal.ZERO) <= 0)) {
            discrepancies.add("Order " + order.getExternalUuid() + " PARTIALLY_FILLED bounds invalid.");
        }

        int ambiguous = 0;
        var unknownOutbox = outboxEventRepository.findByIdempotencyKey("paper-unknown:" + order.getId());
        if (unknownOutbox.isPresent() && unknownOutbox.get().getPublishStatus() == OutboxPublishStatus.PENDING) {
            ambiguous = 1;
            discrepancies.add("Order " + order.getExternalUuid() + " is awaiting UNKNOWN/ambiguous recovery resolution.");
        }

        if (order.getIntent() == OrderIntent.ENTRY && !PaperTradingSupport.OPEN_ORDER_STATUSES.contains(order.getStatus())) {
            var resOutbox = outboxEventRepository.findByIdempotencyKey("risk-res:" + portfolioId + ":" + order.getIdempotencyKey());
            if (resOutbox.isPresent() && resOutbox.get().getPublishStatus() == OutboxPublishStatus.PENDING) {
                discrepancies.add("Terminal ENTRY order " + order.getExternalUuid() + " still holds an active PENDING risk reservation.");
            }
        }
        return ambiguous;
    }

    private FillAggregate aggregateOrderFills(Long orderId) {
        BigDecimal totalQty = PaperTradingSupport.ZERO_12;
        BigDecimal totalNotional = BigDecimal.ZERO;
        int page = 0;
        while (true) {
            Page<PaperOrderFillEntity> slice = fillRepository.findByPaperOrder_IdOrderByFillSequenceAsc(
                orderId, PageRequest.of(page++, PaperTradingSupport.STREAM_BATCH)
            );
            for (PaperOrderFillEntity f : slice.getContent()) {
                totalQty = totalQty.add(f.getFillQty());
                totalNotional = totalNotional.add(f.getFillQty().multiply(f.getFillPrice()));
            }
            if (!slice.hasNext()) {
                break;
            }
        }
        return new FillAggregate(totalQty, totalNotional);
    }

    private PaperTxTotals sumPaperTransactions(Long portfolioId, String currency) {
        BigDecimal fees = PaperTradingSupport.ZERO_8;
        BigDecimal realized = PaperTradingSupport.ZERO_8;
        BigDecimal funding = PaperTradingSupport.ZERO_8;
        long count = 0L;
        long afterId = 0L;
        while (true) {
            Slice<PaperTransactionEntity> slice = paperTransactionRepository
                .findByPortfolio_IdAndSettlementCurrencyAndIdGreaterThanOrderByIdAsc(
                    portfolioId, currency, afterId, PageRequest.of(0, PaperTradingSupport.STREAM_BATCH)
                );
            List<PaperTransactionEntity> batch = slice.getContent();
            if (batch.isEmpty()) {
                break;
            }
            for (PaperTransactionEntity tx : batch) {
                count++;
                PaperTransactionType effective = tx.getTxType() == PaperTransactionType.CORRECTION_REVERSAL
                    ? PaperTransactionType.valueOf(tx.getReversedTxType().name())
                    : tx.getTxType();
                switch (effective) {
                    case FEE -> fees = fees.add(tx.getSignedAmountSettlement());
                    case REALIZED_GROSS_PNL -> realized = realized.add(tx.getSignedAmountSettlement());
                    case FUNDING -> funding = funding.add(tx.getSignedAmountSettlement());
                    default -> {
                    }
                }
                afterId = tx.getId();
            }
            if (!slice.hasNext()) {
                break;
            }
        }
        return new PaperTxTotals(count, fees.setScale(8, RoundingMode.HALF_UP),
            realized.setScale(8, RoundingMode.HALF_UP), funding.setScale(8, RoundingMode.HALF_UP));
    }

    private PortfolioTxTotals sumPortfolioTransactions(Long portfolioId, String currency) {
        BigDecimal fees = PaperTradingSupport.ZERO_8;
        BigDecimal realized = PaperTradingSupport.ZERO_8;
        BigDecimal funding = PaperTradingSupport.ZERO_8;
        BigDecimal cashDeltaTotal = PaperTradingSupport.ZERO_8;
        BigDecimal lockedDeltaTotal = PaperTradingSupport.ZERO_8;
        long afterId = 0L;
        while (true) {
            Slice<PortfolioTransactionEntity> slice = portfolioTransactionRepository
                .findByPortfolio_IdAndSettlementCurrencyAndIdGreaterThanOrderByIdAsc(
                    portfolioId, currency, afterId, PageRequest.of(0, PaperTradingSupport.STREAM_BATCH)
                );
            List<PortfolioTransactionEntity> batch = slice.getContent();
            if (batch.isEmpty()) {
                break;
            }
            for (PortfolioTransactionEntity tx : batch) {
                cashDeltaTotal = cashDeltaTotal.add(tx.getSignedAmountSettlement());
                lockedDeltaTotal = lockedDeltaTotal.add(tx.getMarginDeltaSettlement());
                PortfolioTransactionEntryType effective = tx.getEntryType() == PortfolioTransactionEntryType.CORRECTION_REVERSAL
                    ? PortfolioTransactionEntryType.valueOf(tx.getReversedEntryType().name())
                    : tx.getEntryType();
                switch (effective) {
                    case FEE -> fees = fees.add(tx.getSignedAmountSettlement());
                    case REALIZED_GROSS_PNL -> realized = realized.add(tx.getSignedAmountSettlement());
                    case FUNDING -> funding = funding.add(tx.getSignedAmountSettlement());
                    default -> {
                    }
                }
                afterId = tx.getId();
            }
            if (!slice.hasNext()) {
                break;
            }
        }
        return new PortfolioTxTotals(fees.setScale(8, RoundingMode.HALF_UP),
            realized.setScale(8, RoundingMode.HALF_UP), funding.setScale(8, RoundingMode.HALF_UP));
    }

    private record FillAggregate(BigDecimal totalQty, BigDecimal totalNotional) {
    }

    private record PaperTxTotals(long count, BigDecimal fees, BigDecimal realizedGross, BigDecimal funding) {
    }

    private record PortfolioTxTotals(BigDecimal fees, BigDecimal realizedGross, BigDecimal funding) {
    }
}
