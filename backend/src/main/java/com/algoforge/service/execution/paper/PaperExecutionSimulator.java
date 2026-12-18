package com.algoforge.service.execution.paper;

import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.exception.ResourceNotFoundException;
import com.algoforge.common.mapping.MappingSupport;
import com.algoforge.entity.PaperOrderEntity;
import com.algoforge.entity.PaperTradingSessionEntity;
import com.algoforge.entity.PortfolioEntity;
import com.algoforge.enums.OrderIntent;
import com.algoforge.enums.OrderStatus;
import com.algoforge.enums.OrderType;
import com.algoforge.enums.PaperSessionStatus;
import com.algoforge.enums.TradeSide;
import com.algoforge.repository.PaperOrderRepository;
import com.algoforge.repository.PaperTradingSessionRepository;
import com.algoforge.repository.PortfolioRepository;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.PaperOrderFillResponse;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.SimulatePaperOrderRequest;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.SimulatedMarketObservationInput;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.SimulationCostAssumptionsInput;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Deterministic, explicit-observation paper execution simulator.
 * Never connects to Delta Exchange, never fabricates prices or fee/funding schedules, never fills
 * with stale or look-ahead market observations, and supports partial/multi-fill execution.
 */
@Service
public class PaperExecutionSimulator {

    private final PortfolioRepository portfolioRepository;
    private final PaperTradingSessionRepository sessionRepository;
    private final PaperOrderRepository paperOrderRepository;
    private final PaperFillService paperFillService;
    private final PaperOrderService paperOrderService;
    private final Clock utcClock;
    private final long maxMarketDataAgeSeconds;

    public PaperExecutionSimulator(
        PortfolioRepository portfolioRepository,
        PaperTradingSessionRepository sessionRepository,
        PaperOrderRepository paperOrderRepository,
        PaperFillService paperFillService,
        PaperOrderService paperOrderService,
        Clock utcClock,
        @Value("${algoforge.paper.max-market-data-age-seconds:60}") long maxMarketDataAgeSeconds
    ) {
        this.portfolioRepository = portfolioRepository;
        this.sessionRepository = sessionRepository;
        this.paperOrderRepository = paperOrderRepository;
        this.paperFillService = paperFillService;
        this.paperOrderService = paperOrderService;
        this.utcClock = utcClock;
        this.maxMarketDataAgeSeconds = maxMarketDataAgeSeconds;
    }

    @Transactional
    @PreAuthorize("hasAuthority('PAPER_TRADE_EXECUTE')")
    public PaperOrderFillResponse simulateExecution(
        UUID orderUuid,
        SimulatePaperOrderRequest request,
        Long actorUserId,
        Collection<? extends GrantedAuthority> authorities,
        String sourceIp,
        String correlationId
    ) {
        Instant nowUtc = utcClock.instant();
        // Canonical lock order: Portfolio -> Session -> Order -> Position -> Outbox
        Long portfolioId = paperOrderRepository.findPortfolioIdByExternalUuid(orderUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Paper order was not found."));
        Long sessionId = paperOrderRepository.findSessionIdByExternalUuid(orderUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Paper order was not found."));
        PortfolioEntity portfolio = portfolioRepository.findByIdForUpdate(portfolioId)
            .orElseThrow(() -> new ResourceNotFoundException("Portfolio was not found."));
        PaperTradingSessionEntity session = sessionRepository.findByIdForUpdate(sessionId)
            .orElseThrow(() -> new ResourceNotFoundException("Paper trading session was not found."));
        PaperOrderEntity order = paperOrderRepository.findByExternalUuidForUpdate(orderUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Paper order was not found."));

        PaperTradingSupport.enforcePortfolioOwner(portfolio, actorUserId, "Only the owner may simulate paper executions.");
        paperOrderService.enforceNotAmbiguous(order);

        if (order.getIntent() == OrderIntent.ENTRY && session.getSessionStatus() != PaperSessionStatus.RUNNING) {
            throw new BusinessRuleViolationException(
                "PAPER_SESSION_NOT_RUNNING",
                "Cannot simulate ENTRY fills when paper session status is " + session.getSessionStatus() + "."
            );
        }

        // First transition SUBMITTED -> ACKNOWLEDGED cleanly if simulator has not acknowledged yet
        if (order.getStatus() == OrderStatus.SUBMITTED) {
            PaperTradingSupport.validateOrderTransition(OrderStatus.SUBMITTED, OrderStatus.ACKNOWLEDGED);
            order.setStatus(OrderStatus.ACKNOWLEDGED);
            order = paperOrderRepository.saveAndFlush(order);
        }

        SimulatedMarketObservationInput obs = request.marketObservation();
        PaperTradingSupport.validateMarketObservation(
            obs, nowUtc, maxMarketDataAgeSeconds, MappingSupport.preserveUtc(order.getCreatedAtUtc())
        );

        SimulationCostAssumptionsInput costs = request.costAssumptions();
        BigDecimal feeRateBps = MappingSupport.requireScaleAtMost(costs.configuredFeeRateBps(), 6, "configuredFeeRateBps");
        BigDecimal slippageBps = MappingSupport.requireScaleAtMost(costs.configuredSlippageBps(), 6, "configuredSlippageBps");

        BigDecimal fillPrice = determineExecutionPrice(order, obs, slippageBps);
        var replay = paperFillService.tryReplayExistingFill(order, request.fillIdempotencyKey(), fillPrice, request.maxFillQty());
        if (replay.isPresent()) {
            return replay.get();
        }
        BigDecimal fillQty = determineFillQuantity(order, obs, request.maxFillQty());

        BigDecimal fillNotional = fillQty.multiply(fillPrice).setScale(8, RoundingMode.HALF_UP);
        BigDecimal simulatedFee = fillNotional.multiply(feeRateBps)
            .divide(PaperTradingSupport.TEN_THOUSAND, 8, RoundingMode.HALF_UP);

        BigDecimal slippageSignedDollar = order.getDirection() == TradeSide.LONG
            ? fillPrice.subtract(order.getRequestedPrice()).multiply(fillQty).setScale(8, RoundingMode.HALF_UP)
            : order.getRequestedPrice().subtract(fillPrice).multiply(fillQty).setScale(8, RoundingMode.HALF_UP);

        BigDecimal realizedSlippageBps = order.getDirection() == TradeSide.LONG
            ? fillPrice.subtract(order.getRequestedPrice())
                .multiply(PaperTradingSupport.TEN_THOUSAND)
                .divide(order.getRequestedPrice(), 6, RoundingMode.HALF_UP)
            : order.getRequestedPrice().subtract(fillPrice)
                .multiply(PaperTradingSupport.TEN_THOUSAND)
                .divide(order.getRequestedPrice(), 6, RoundingMode.HALF_UP);

        return paperFillService.applySimulatedFill(
            order.getExternalUuid(),
            request.fillIdempotencyKey(),
            fillQty,
            fillPrice,
            simulatedFee,
            realizedSlippageBps,
            slippageSignedDollar,
            costs.feeRole(),
            MappingSupport.preserveUtc(obs.observedAtUtc()),
            actorUserId,
            authorities,
            sourceIp,
            correlationId
        );
    }

    private BigDecimal determineExecutionPrice(
        PaperOrderEntity order,
        SimulatedMarketObservationInput obs,
        BigDecimal configuredSlippageBps
    ) {
        BigDecimal bid = obs.bidPrice();
        BigDecimal ask = obs.askPrice();
        BigDecimal mark = obs.markPrice();

        if (order.getOrderType() == OrderType.MARKET || order.getOrderType() == OrderType.STOP_MARKET) {
            if (order.getOrderType() == OrderType.STOP_MARKET) {
                boolean triggered = order.getDirection() == TradeSide.LONG
                    ? mark.compareTo(order.getRequestedPrice()) >= 0
                    : mark.compareTo(order.getRequestedPrice()) <= 0;
                if (!triggered) {
                    throw new BusinessRuleViolationException(
                        "STOP_PRICE_NOT_TRIGGERED",
                        "Simulated mark price " + mark + " has not reached stop price " + order.getRequestedPrice() + "."
                    );
                }
            }
            BigDecimal slipFactor = configuredSlippageBps.divide(PaperTradingSupport.TEN_THOUSAND, 12, RoundingMode.HALF_UP);
            if (order.getDirection() == TradeSide.LONG) {
                return ask.multiply(BigDecimal.ONE.add(slipFactor)).setScale(8, RoundingMode.HALF_UP);
            }
            return bid.multiply(BigDecimal.ONE.subtract(slipFactor)).max(new BigDecimal("0.00000001"))
                .setScale(8, RoundingMode.HALF_UP);
        }

        if (order.getOrderType() == OrderType.LIMIT || order.getOrderType() == OrderType.STOP_LIMIT) {
            BigDecimal limit = order.getRequestedPrice();
            if (order.getDirection() == TradeSide.LONG) {
                if (ask.compareTo(limit) > 0) {
                    throw new BusinessRuleViolationException(
                        "LIMIT_PRICE_NOT_CROSSED",
                        "Market ask " + ask + " is above LONG limit price " + limit + "."
                    );
                }
                return ask.min(limit).setScale(8, RoundingMode.HALF_UP);
            }
            if (bid.compareTo(limit) < 0) {
                throw new BusinessRuleViolationException(
                    "LIMIT_PRICE_NOT_CROSSED",
                    "Market bid " + bid + " is below SHORT limit price " + limit + "."
                );
            }
            return bid.max(limit).setScale(8, RoundingMode.HALF_UP);
        }

        throw new BusinessRuleViolationException("UNSUPPORTED_PAPER_ORDER_TYPE", "Unsupported order type: " + order.getOrderType());
    }

    private BigDecimal determineFillQuantity(
        PaperOrderEntity order,
        SimulatedMarketObservationInput obs,
        BigDecimal maxFillQty
    ) {
        BigDecimal remaining = order.getRemainingQuantity();
        BigDecimal qty = remaining;
        if (obs.availableLiquidityQty() != null && obs.availableLiquidityQty().compareTo(qty) < 0) {
            qty = obs.availableLiquidityQty();
        }
        if (maxFillQty != null && maxFillQty.compareTo(qty) < 0) {
            qty = maxFillQty;
        }
        if (qty.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessRuleViolationException("NO_SIMULATED_LIQUIDITY", "Available liquidity is non-positive.");
        }
        return qty.setScale(12, RoundingMode.DOWN);
    }
}
