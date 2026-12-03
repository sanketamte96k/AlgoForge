package com.algoforge.service.risk;

import com.algoforge.entity.EmergencyStopEventEntity;
import com.algoforge.entity.OutboxEventEntity;
import com.algoforge.entity.PortfolioEntity;
import com.algoforge.enums.AccountScope;
import com.algoforge.enums.LiveOrderStatus;
import com.algoforge.enums.LivePositionStatus;
import com.algoforge.enums.OrderStatus;
import com.algoforge.enums.OutboxPublishStatus;
import com.algoforge.enums.PositionStatus;
import com.algoforge.repository.OrderRepository;
import com.algoforge.repository.OutboxEventRepository;
import com.algoforge.repository.PaperOrderRepository;
import com.algoforge.repository.PaperPositionRepository;
import com.algoforge.repository.PositionRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/**
 * Safe Phase 16.4.2.7 execution adapter: records future execution cancellation / close intent in
 * {@code outbox_events} without placing live orders, touching Delta Exchange, or claiming open
 * positions are closed.
 */
@Component
public class DisabledExecutionEmergencyControlAdapter implements EmergencyExecutionControlPort {

    private static final List<OrderStatus> PENDING_PAPER_ORDER_STATUSES = List.of(
        OrderStatus.CREATED,
        OrderStatus.SUBMITTED,
        OrderStatus.ACKNOWLEDGED,
        OrderStatus.PARTIALLY_FILLED
    );
    private static final List<LiveOrderStatus> PENDING_LIVE_ORDER_STATUSES = List.of(
        LiveOrderStatus.CREATED,
        LiveOrderStatus.SUBMITTED,
        LiveOrderStatus.ACKNOWLEDGED,
        LiveOrderStatus.PARTIALLY_FILLED
    );
    private static final List<PositionStatus> OPEN_PAPER_STATUSES = List.of(
        PositionStatus.OPEN,
        PositionStatus.CLOSING
    );
    private static final List<LivePositionStatus> OPEN_LIVE_STATUSES = List.of(
        LivePositionStatus.OPEN,
        LivePositionStatus.CLOSING,
        LivePositionStatus.RECONCILING
    );

    private final PaperOrderRepository paperOrderRepository;
    private final OrderRepository orderRepository;
    private final PaperPositionRepository paperPositionRepository;
    private final PositionRepository positionRepository;
    private final OutboxEventRepository outboxEventRepository;
    private final ObjectMapper objectMapper;

    public DisabledExecutionEmergencyControlAdapter(
        PaperOrderRepository paperOrderRepository,
        OrderRepository orderRepository,
        PaperPositionRepository paperPositionRepository,
        PositionRepository positionRepository,
        OutboxEventRepository outboxEventRepository,
        ObjectMapper objectMapper
    ) {
        this.paperOrderRepository = paperOrderRepository;
        this.orderRepository = orderRepository;
        this.paperPositionRepository = paperPositionRepository;
        this.positionRepository = positionRepository;
        this.outboxEventRepository = outboxEventRepository;
        this.objectMapper = objectMapper;
    }

    @Override
    public EmergencyControlDispatchResult requestPendingEntriesCancellation(
        PortfolioEntity portfolio,
        EmergencyStopEventEntity stopEvent,
        String correlationId,
        Instant occurredAtUtc
    ) {
        int pendingCount = countPendingOrders(portfolio);
        String idempKey = "emg-cancel-pending:" + stopEvent.getExternalUuid();
        if (outboxEventRepository.findByIdempotencyKey(idempKey).isEmpty()) {
            saveControlOutbox(
                portfolio,
                stopEvent,
                "EMERGENCY_PENDING_ENTRIES_CANCEL_REQUESTED",
                idempKey,
                correlationId,
                Map.of(
                    "portfolioUuid", portfolio.getExternalUuid().toString(),
                    "accountScope", portfolio.getAccountScope().name(),
                    "stopUuid", stopEvent.getExternalUuid().toString(),
                    "pendingOrdersCount", pendingCount,
                    "executed", false,
                    "occurredAtUtc", occurredAtUtc.toString()
                )
            );
        }
        return new EmergencyControlDispatchResult(
            pendingCount,
            0,
            false,
            false,
            "DEFERRED_PENDING_CANCELLATION_REQUESTED"
        );
    }

    @Override
    public EmergencyControlDispatchResult requestEmergencyPositionClose(
        PortfolioEntity portfolio,
        EmergencyStopEventEntity stopEvent,
        String correlationId,
        Instant occurredAtUtc
    ) {
        int openPositionsCount = countOpenPositions(portfolio);
        String idempKey = "emg-close-positions:" + stopEvent.getExternalUuid();
        if (outboxEventRepository.findByIdempotencyKey(idempKey).isEmpty()) {
            saveControlOutbox(
                portfolio,
                stopEvent,
                "EMERGENCY_POSITION_CLOSE_REQUESTED",
                idempKey,
                correlationId,
                Map.of(
                    "portfolioUuid", portfolio.getExternalUuid().toString(),
                    "accountScope", portfolio.getAccountScope().name(),
                    "stopUuid", stopEvent.getExternalUuid().toString(),
                    "openPositionsCount", openPositionsCount,
                    "executed", false,
                    "reconciliationRequired", true,
                    "occurredAtUtc", occurredAtUtc.toString()
                )
            );
        }
        return new EmergencyControlDispatchResult(
            0,
            openPositionsCount,
            false,
            true,
            "DEFERRED_CLOSE_REQUEST_RECONCILIATION_REQUIRED"
        );
    }

    private int countPendingOrders(PortfolioEntity portfolio) {
        long count = portfolio.getAccountScope() == AccountScope.PAPER
            ? paperOrderRepository.countByPaperTradingSession_Portfolio_IdAndStatusIn(
                portfolio.getId(), PENDING_PAPER_ORDER_STATUSES)
            : orderRepository.countByPortfolioIdAndStatusIn(
                portfolio.getId(), PENDING_LIVE_ORDER_STATUSES);
        return (int) Math.min(Integer.MAX_VALUE, count);
    }

    private int countOpenPositions(PortfolioEntity portfolio) {
        long count = portfolio.getAccountScope() == AccountScope.PAPER
            ? paperPositionRepository.countByPortfolio_IdAndStatusIn(
                portfolio.getId(), OPEN_PAPER_STATUSES)
            : positionRepository.countByPortfolio_IdAndStatusIn(
                portfolio.getId(), OPEN_LIVE_STATUSES);
        return (int) Math.min(Integer.MAX_VALUE, count);
    }

    private void saveControlOutbox(
        PortfolioEntity portfolio,
        EmergencyStopEventEntity stopEvent,
        String eventType,
        String idempKey,
        String correlationId,
        Map<String, Object> payload
    ) {
        OutboxEventEntity outbox = new OutboxEventEntity();
        outbox.setAggregateType("EMERGENCY_EXECUTION_CONTROL");
        outbox.setAggregateId(portfolio.getId());
        outbox.setEventType(eventType);
        outbox.setIdempotencyKey(RiskCalculationSupport.truncate(idempKey, 128));
        outbox.setCorrelationId(RiskCalculationSupport.resolveCorrelationId(correlationId));
        outbox.setPublishStatus(OutboxPublishStatus.PENDING);
        outbox.setRetryCount((byte) 0);
        try {
            outbox.setPayloadJson(objectMapper.writeValueAsString(payload));
        } catch (JacksonException ex) {
            outbox.setPayloadJson("{\"status\":\"SERIALIZATION_FALLBACK\"}");
        }
        outboxEventRepository.saveAndFlush(outbox);
    }
}
