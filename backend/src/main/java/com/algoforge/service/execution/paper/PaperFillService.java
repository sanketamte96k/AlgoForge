package com.algoforge.service.execution.paper;

import com.algoforge.common.api.PagedData;
import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.exception.DuplicateResourceException;
import com.algoforge.common.exception.ResourceNotFoundException;
import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.entity.FeeRecordEntity;
import com.algoforge.entity.OutboxEventEntity;
import com.algoforge.entity.PaperOrderEntity;
import com.algoforge.entity.PaperOrderFillEntity;
import com.algoforge.entity.PaperTradingSessionEntity;
import com.algoforge.entity.PaperTransactionEntity;
import com.algoforge.entity.PortfolioEntity;
import com.algoforge.enums.AccountScope;
import com.algoforge.enums.AuditActorType;
import com.algoforge.enums.FeeRole;
import com.algoforge.enums.OrderIntent;
import com.algoforge.enums.OrderStatus;
import com.algoforge.enums.OutboxPublishStatus;
import com.algoforge.enums.PaperTransactionType;
import com.algoforge.enums.SecurityEventOutcome;
import com.algoforge.enums.SecurityEventSeverity;
import com.algoforge.repository.FeeRecordRepository;
import com.algoforge.repository.OutboxEventRepository;
import com.algoforge.repository.PaperOrderFillRepository;
import com.algoforge.repository.PaperOrderRepository;
import com.algoforge.repository.PaperTradingSessionRepository;
import com.algoforge.repository.PaperTransactionRepository;
import com.algoforge.repository.PortfolioRepository;
import com.algoforge.service.audit.SecurityAuditService;
import com.algoforge.service.execution.paper.PaperPositionService.PositionFillOutcome;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.PaperOrderFillResponse;
import com.algoforge.service.notification.NotificationService;
import com.algoforge.service.notification.dto.NotificationDtos.CreateNotificationCommand;
import com.algoforge.service.portfolio.PortfolioLedgerService;
import com.algoforge.service.portfolio.dto.PortfolioDtos.PostPortfolioTransactionRequest;
import com.algoforge.enums.PortfolioTransactionEntryType;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Atomic simulated fill processor enforcing fill idempotency, F-05 fillSequence bounds (<= 32767),
 * cumulative order quantity invariants, {@code paper_positions} updates, dual-ledger posting via
 * {@link PortfolioLedgerService} + {@code paper_transactions}, fee records, and risk-reservation release.
 */
@Service
public class PaperFillService {

    private static final String FILL_IDEMP_AGGREGATE = "PAPER_FILL_IDEMPOTENCY";
    private static final int MAX_FILL_SEQUENCE = Short.MAX_VALUE; // 32767 (F-05 SMALLINT UNSIGNED / Short bound)

    private final PortfolioRepository portfolioRepository;
    private final PaperTradingSessionRepository sessionRepository;
    private final PaperOrderRepository paperOrderRepository;
    private final PaperOrderFillRepository fillRepository;
    private final PaperTransactionRepository paperTransactionRepository;
    private final FeeRecordRepository feeRecordRepository;
    private final OutboxEventRepository outboxEventRepository;
    private final PaperPositionService paperPositionService;
    private final PortfolioLedgerService portfolioLedgerService;
    private final PaperOrderService paperOrderService;
    private final SecurityAuditService securityAuditService;
    private final NotificationService notificationService;
    private final ObjectMapper objectMapper;

    public PaperFillService(
        PortfolioRepository portfolioRepository,
        PaperTradingSessionRepository sessionRepository,
        PaperOrderRepository paperOrderRepository,
        PaperOrderFillRepository fillRepository,
        PaperTransactionRepository paperTransactionRepository,
        FeeRecordRepository feeRecordRepository,
        OutboxEventRepository outboxEventRepository,
        PaperPositionService paperPositionService,
        PortfolioLedgerService portfolioLedgerService,
        PaperOrderService paperOrderService,
        SecurityAuditService securityAuditService,
        NotificationService notificationService,
        ObjectMapper objectMapper
    ) {
        this.portfolioRepository = portfolioRepository;
        this.sessionRepository = sessionRepository;
        this.paperOrderRepository = paperOrderRepository;
        this.fillRepository = fillRepository;
        this.paperTransactionRepository = paperTransactionRepository;
        this.feeRecordRepository = feeRecordRepository;
        this.outboxEventRepository = outboxEventRepository;
        this.paperPositionService = paperPositionService;
        this.portfolioLedgerService = portfolioLedgerService;
        this.paperOrderService = paperOrderService;
        this.securityAuditService = securityAuditService;
        this.notificationService = notificationService;
        this.objectMapper = objectMapper;
    }

    @Transactional
    @PreAuthorize("hasAuthority('PAPER_TRADE_EXECUTE')")
    public PaperOrderFillResponse applySimulatedFill(
        UUID orderUuid,
        String fillIdempotencyKey,
        BigDecimal fillQty,
        BigDecimal fillPrice,
        BigDecimal simulatedFee,
        BigDecimal simulatedSlippageBps,
        BigDecimal slippageDollarVsReq,
        FeeRole feeRole,
        Instant filledAtUtc,
        Long actorUserId,
        Collection<? extends GrantedAuthority> authorities,
        String sourceIp,
        String correlationId
    ) {
        String corrId = PaperTradingSupport.resolveCorrelationId(correlationId);
        // Canonical lock order: portfolios -> paper_trading_sessions -> paper_orders -> outbox
        PaperOrderEntity orderLookup = paperOrderRepository.findByExternalUuid(orderUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Paper order was not found."));
        PortfolioEntity portfolio = portfolioRepository.findByIdForUpdate(
            orderLookup.getPaperTradingSession().getPortfolio().getId()
        ).orElseThrow(() -> new ResourceNotFoundException("Portfolio was not found."));
        PaperTradingSessionEntity session = sessionRepository.findByIdForUpdate(orderLookup.getPaperTradingSession().getId())
            .orElseThrow(() -> new ResourceNotFoundException("Paper trading session was not found."));
        PaperOrderEntity order = paperOrderRepository.findByExternalUuidForUpdate(orderUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Paper order was not found."));

        PaperTradingSupport.enforcePortfolioOwner(portfolio, actorUserId, "Only the owner may process paper fills.");
        paperOrderService.enforceNotAmbiguous(order);

        String cleanKey = fillIdempotencyKey.trim();
        String outboxFillKey = "paper-fill:" + order.getId() + ":" + cleanKey;
        Optional<OutboxEventEntity> existingFillOutbox = outboxEventRepository.findByIdempotencyKeyForUpdate(outboxFillKey);
        if (existingFillOutbox.isPresent()) {
            return handleIdempotentFillReplay(existingFillOutbox.get(), fillQty, fillPrice);
        }

        if (order.getStatus() == OrderStatus.FILLED
            || order.getStatus() == OrderStatus.CANCELLED
            || order.getStatus() == OrderStatus.REJECTED
            || order.getStatus() == OrderStatus.EXPIRED) {
            throw new BusinessRuleViolationException(
                "ORDER_IN_TERMINAL_STATE",
                "Cannot fill paper order in terminal status " + order.getStatus() + "."
            );
        }

        BigDecimal scaledQty = fillQty.setScale(12, RoundingMode.UNNECESSARY);
        BigDecimal scaledPrice = fillPrice.setScale(8, RoundingMode.HALF_UP);
        BigDecimal scaledFee = simulatedFee.setScale(8, RoundingMode.HALF_UP);
        BigDecimal scaledSlipBps = simulatedSlippageBps.setScale(6, RoundingMode.HALF_UP);

        if (scaledQty.compareTo(BigDecimal.ZERO) <= 0 || scaledQty.compareTo(order.getRemainingQuantity()) > 0) {
            throw new BusinessRuleViolationException(
                "FILL_QUANTITY_EXCEEDS_REMAINING",
                "Fill quantity " + scaledQty + " exceeds remaining quantity " + order.getRemainingQuantity() + "."
            );
        }

        int existingFillCount = countExistingFills(order.getId());
        if (existingFillCount >= MAX_FILL_SEQUENCE) {
            throw new BusinessRuleViolationException(
                "FILL_SEQUENCE_LIMIT_EXCEEDED",
                "Maximum fill sequence (" + MAX_FILL_SEQUENCE + ") reached for order."
            );
        }
        short fillSeq = (short) (existingFillCount + 1);

        BigDecimal oldFilled = order.getFilledQuantity();
        BigDecimal newFilled = oldFilled.add(scaledQty).setScale(12, RoundingMode.UNNECESSARY);
        BigDecimal newRemaining = order.getQuantity().subtract(newFilled).setScale(12, RoundingMode.UNNECESSARY);
        if (newFilled.compareTo(order.getQuantity()) > 0 || newRemaining.compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessRuleViolationException("ORDER_OVERFILL_FORBIDDEN", "Cumulative fills exceed ordered quantity.");
        }

        BigDecimal prevCost = order.getSimulatedAvgFillPrice() == null
            ? BigDecimal.ZERO
            : order.getSimulatedAvgFillPrice().multiply(oldFilled);
        BigDecimal avgFillPrice = prevCost.add(scaledQty.multiply(scaledPrice))
            .divide(newFilled, 8, RoundingMode.HALF_UP);

        OrderStatus nextStatus = newRemaining.compareTo(BigDecimal.ZERO) == 0
            ? OrderStatus.FILLED
            : OrderStatus.PARTIALLY_FILLED;
        PaperTradingSupport.validateOrderTransition(order.getStatus(), nextStatus);

        order.setFilledQuantity(newFilled);
        order.setRemainingQuantity(newRemaining);
        order.setSimulatedAvgFillPrice(avgFillPrice);
        order.setStatus(nextStatus);
        order = paperOrderRepository.saveAndFlush(order);

        PaperOrderFillEntity fill = new PaperOrderFillEntity();
        fill.setExternalUuid(UuidV7Generator.generate());
        fill.setPaperOrder(order);
        fill.setFillSequence(fillSeq);
        fill.setFillQty(scaledQty);
        fill.setFillPrice(scaledPrice);
        fill.setSimulatedFee(scaledFee);
        fill.setSimulatedSlippageBps(scaledSlipBps);
        fill.setFilledAtUtc(filledAtUtc);
        fill = fillRepository.saveAndFlush(fill);

        String scopedFillLedgerKey = order.getId() + ":" + fillSeq + ":" + cleanKey;
        PositionFillOutcome posOutcome = paperPositionService.applyFillToPosition(
            order, scaledQty, scaledPrice, scaledFee, slippageDollarVsReq,
            scopedFillLedgerKey, filledAtUtc, actorUserId, authorities, sourceIp, corrId
        );
        order.setPaperPosition(posOutcome.position());
        order = paperOrderRepository.saveAndFlush(order);

        // Post simulated FEE cleanly to PortfolioLedgerService + PaperTransactionEntity + FeeRecordEntity
        String currency = portfolio.getReportingCurrency();
        portfolioLedgerService.postTransactionForLockedPortfolio(
            portfolio,
            new PostPortfolioTransactionRequest(
                AccountScope.PAPER,
                PaperTradingSupport.truncate("ptran-fee:" + scopedFillLedgerKey, 128),
                PortfolioTransactionEntryType.FEE,
                currency,
                scaledFee.negate(),
                PaperTradingSupport.ZERO_8,
                null,
                "PAPER_ORDER",
                order.getId(),
                filledAtUtc
            ),
            actorUserId, authorities, sourceIp, corrId
        );

        PaperTransactionEntity feePtx = new PaperTransactionEntity();
        feePtx.setExternalUuid(UuidV7Generator.generate());
        feePtx.setPortfolio(portfolio);
        feePtx.setPaperTradingSession(session);
        feePtx.setPaperOrder(order);
        feePtx.setPaperPosition(posOutcome.position());
        feePtx.setIdempotencyKey(PaperTradingSupport.truncate("ptx-fee:" + scopedFillLedgerKey, 128));
        feePtx.setTxType(PaperTransactionType.FEE);
        feePtx.setCountsTowardTradingPnl(Boolean.TRUE);
        feePtx.setSettlementCurrency(currency);
        feePtx.setSignedAmountSettlement(scaledFee.negate());
        feePtx.setOccurredAtUtc(filledAtUtc);
        paperTransactionRepository.saveAndFlush(feePtx);

        FeeRecordEntity feeRec = new FeeRecordEntity();
        feeRec.setExternalUuid(UuidV7Generator.generate());
        feeRec.setPortfolio(portfolio);
        feeRec.setPaperOrder(order);
        feeRec.setPaperOrderFill(fill);
        feeRec.setIdempotencyKey(PaperTradingSupport.truncate("fee:" + scopedFillLedgerKey, 128));
        feeRec.setFeeCurrency(currency);
        feeRec.setFeeAmount(scaledFee);
        feeRec.setReportingCurrency(currency);
        feeRec.setFeeReportingEquiv(scaledFee);
        feeRec.setFeeRole(feeRole);
        feeRec.setChargedAtUtc(filledAtUtc);
        feeRecordRepository.saveAndFlush(feeRec);

        // Release risk reservation once ENTRY order is completely FILLED (open position + locked margin now hold exposure)
        if (order.getIntent() == OrderIntent.ENTRY && order.getStatus() == OrderStatus.FILLED) {
            paperOrderService.releaseReservationIfPresent(
                portfolio, order.getIdempotencyKey(), "Entry order fully filled",
                actorUserId, authorities, sourceIp, corrId
            );
        }

        // Persist idempotent fill completion marker inside same atomic transaction
        recordFillIdempotencyMarker(outboxFillKey, order, fill, scaledQty, scaledPrice, corrId);

        securityAuditService.recordSecurityAndAudit(
            portfolio.getUser(), AuditActorType.JAVA_EXECUTION, null,
            "PAPER_ORDER_FILL_APPLIED", SecurityEventSeverity.INFO, SecurityEventOutcome.SUCCESS,
            "PAPER_ORDER_FILL", fill.getExternalUuid().toString(),
            "Applied simulated fill #" + fillSeq + " qty=" + scaledQty.toPlainString()
                + " @" + scaledPrice.toPlainString() + " fee=" + scaledFee.toPlainString(),
            null,
            Map.of(
                "orderUuid", order.getExternalUuid().toString(),
                "fillUuid", fill.getExternalUuid().toString(),
                "fillSeq", fillSeq,
                "status", order.getStatus().name(),
                "remainingQty", order.getRemainingQuantity().toPlainString()
            ),
            sourceIp, corrId
        );

        if (order.getStatus() == OrderStatus.FILLED) {
            notificationService.createNotification(new CreateNotificationCommand(
                portfolio.getUser().getId(),
                "PAPER_FILL",
                null,
                "PAPER",
                null,
                null,
                null,
                Map.of(
                    "portfolioUuid", portfolio.getExternalUuid().toString(),
                    "sessionUuid", session.getExternalUuid().toString(),
                    "orderUuid", order.getExternalUuid().toString(),
                    "fillUuid", fill.getExternalUuid().toString(),
                    "symbol", order.getInstrument().getSymbol(),
                    "direction", order.getDirection().name(),
                    "filledQty", order.getFilledQuantity().toPlainString(),
                    "avgFillPrice", order.getSimulatedAvgFillPrice().toPlainString()
                ),
                "paper-order-filled:" + order.getExternalUuid(),
                corrId,
                null,
                null,
                session.getExternalUuid(),
                order.getExternalUuid(),
                null
            ));
        }

        return PaperTradingSupport.toFillResponse(fill);
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('PAPER_READ')")
    public PagedData<PaperOrderFillResponse> listFillsForOrder(
        UUID orderUuid,
        Long actorUserId,
        boolean canAuditRead,
        Pageable pageable
    ) {
        PaperOrderEntity order = paperOrderRepository.findByExternalUuid(orderUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Paper order was not found."));
        PaperTradingSupport.enforcePortfolioReadable(
            order.getPaperTradingSession().getPortfolio(), actorUserId, canAuditRead,
            "You do not have permission to view paper fills for this order."
        );
        Page<PaperOrderFillEntity> page = fillRepository.findByPaperOrder_IdOrderByFillSequenceAsc(order.getId(), pageable);
        return PagedData.fromPage(page, PaperTradingSupport::toFillResponse);
    }

    private int countExistingFills(Long orderId) {
        int count = 0;
        int pageIdx = 0;
        while (true) {
            var slice = fillRepository.findByPaperOrder_IdOrderByFilledAtUtcAscIdAsc(
                orderId, PageRequest.of(pageIdx++, PaperTradingSupport.STREAM_BATCH)
            );
            count += slice.getNumberOfElements();
            if (!slice.hasNext()) {
                break;
            }
        }
        return count;
    }

    @Transactional
    Optional<PaperOrderFillResponse> tryReplayExistingFill(
        PaperOrderEntity order,
        String fillIdempotencyKey,
        BigDecimal resolvedPrice,
        BigDecimal requestedMaxFillQty
    ) {
        String outboxFillKey = "paper-fill:" + order.getId() + ":" + fillIdempotencyKey.trim();
        Optional<OutboxEventEntity> existingOpt = outboxEventRepository.findByIdempotencyKeyForUpdate(outboxFillKey);
        return existingOpt.map(outbox -> resolveReplayFromOutbox(outbox, requestedMaxFillQty, resolvedPrice));
    }

    private PaperOrderFillResponse handleIdempotentFillReplay(
        OutboxEventEntity outbox,
        BigDecimal requestedQty,
        BigDecimal requestedPrice
    ) {
        return resolveReplayFromOutbox(outbox, requestedQty, requestedPrice);
    }

    private PaperOrderFillResponse resolveReplayFromOutbox(
        OutboxEventEntity outbox,
        BigDecimal expectedQtyOrNull,
        BigDecimal expectedPrice
    ) {
        try {
            JsonNode node = objectMapper.readTree(outbox.getPayloadJson());
            BigDecimal prevQty = new BigDecimal(node.path("fillQty").asString("0"));
            BigDecimal prevPrice = new BigDecimal(node.path("fillPrice").asString("0"));
            if (prevPrice.compareTo(expectedPrice) != 0
                || (expectedQtyOrNull != null && prevQty.compareTo(expectedQtyOrNull) != 0)) {
                throw new DuplicateResourceException(
                    "DUPLICATE_FILL_IDEMPOTENCY",
                    "Fill idempotencyKey already processed with different parameters."
                );
            }
            UUID fillUuid = UUID.fromString(node.path("fillUuid").asString());
            PaperOrderFillEntity existing = fillRepository.findByExternalUuid(fillUuid)
                .orElseThrow(() -> new ResourceNotFoundException("Recorded fill missing during idempotent replay."));
            return PaperTradingSupport.toFillResponse(existing);
        } catch (DuplicateResourceException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BusinessRuleViolationException("INVALID_FILL_REPLAY_STATE", "Unable to replay fill idempotency record.");
        }
    }

    private void recordFillIdempotencyMarker(
        String outboxFillKey,
        PaperOrderEntity order,
        PaperOrderFillEntity fill,
        BigDecimal qty,
        BigDecimal price,
        String corrId
    ) {
        OutboxEventEntity marker = new OutboxEventEntity();
        marker.setAggregateType(FILL_IDEMP_AGGREGATE);
        marker.setAggregateId(order.getId());
        marker.setEventType("PAPER_FILL_RECORDED");
        marker.setIdempotencyKey(PaperTradingSupport.truncate(outboxFillKey, 128));
        marker.setCorrelationId(corrId);
        marker.setPublishStatus(OutboxPublishStatus.PUBLISHED);
        marker.setPublishedAtUtc(fill.getFilledAtUtc());
        marker.setRetryCount((byte) 0);
        try {
            marker.setPayloadJson(objectMapper.writeValueAsString(Map.of(
                "fillUuid", fill.getExternalUuid().toString(),
                "fillSeq", fill.getFillSequence(),
                "fillQty", qty.toPlainString(),
                "fillPrice", price.toPlainString()
            )));
        } catch (JacksonException ex) {
            throw new IllegalStateException("Failed to serialize fill idempotency payload.", ex);
        }
        outboxEventRepository.saveAndFlush(marker);
    }
}
