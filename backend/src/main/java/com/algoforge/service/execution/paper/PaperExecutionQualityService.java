package com.algoforge.service.execution.paper;

import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.exception.ResourceNotFoundException;
import com.algoforge.common.mapping.MappingSupport;
import com.algoforge.entity.PaperOrderEntity;
import com.algoforge.entity.PaperOrderFillEntity;
import com.algoforge.entity.PortfolioEntity;
import com.algoforge.enums.AccountScope;
import com.algoforge.enums.OrderStatus;
import com.algoforge.repository.PaperOrderFillRepository;
import com.algoforge.repository.PaperOrderRepository;
import com.algoforge.repository.PortfolioRepository;
import com.algoforge.service.execution.paper.dto.PaperOperationsDtos.ExecutionQualityMetricsResponse;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Workstream C: Simulated paper execution quality telemetry computing bounded latencies,
 * simulated slippage bps/settlement cost, partial-fill/rejection/cancellation ratios, and
 * unfilled order exposure, with explicit simulation disclosure.
 */
@Service
public class PaperExecutionQualityService {

    private static final BigDecimal ONE_HUNDRED = new BigDecimal("100");
    private static final String SIMULATION_DISCLAIMER =
        "Simulated fill quality reflects internal paper-execution cost assumptions and does NOT represent live Delta Exchange fill liquidity.";

    private final PortfolioRepository portfolioRepository;
    private final PaperOrderRepository paperOrderRepository;
    private final PaperOrderFillRepository fillRepository;
    private final Clock utcClock;

    public PaperExecutionQualityService(
        PortfolioRepository portfolioRepository,
        PaperOrderRepository paperOrderRepository,
        PaperOrderFillRepository fillRepository,
        Clock utcClock
    ) {
        this.portfolioRepository = portfolioRepository;
        this.paperOrderRepository = paperOrderRepository;
        this.fillRepository = fillRepository;
        this.utcClock = utcClock;
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('PAPER_READ')")
    public ExecutionQualityMetricsResponse computeExecutionQuality(
        UUID portfolioUuid,
        String rawCurrency,
        Long actorUserId,
        boolean canAuditRead
    ) {
        PortfolioEntity portfolio = portfolioRepository.findByExternalUuid(portfolioUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Paper portfolio was not found."));
        if (portfolio.getAccountScope() != AccountScope.PAPER) {
            throw new BusinessRuleViolationException("PAPER_SCOPE_REQUIRED", "Execution quality endpoint requires a PAPER portfolio.");
        }
        PaperTradingSupport.enforcePortfolioReadable(
            portfolio, actorUserId, canAuditRead, "You do not have permission to view execution quality."
        );

        String currency = PaperTradingSupport.resolveCurrency(rawCurrency, portfolio);
        Instant nowUtc = utcClock.instant();

        long totalOrders = 0L;
        long filledOrders = 0L;
        long partiallyFilledOrders = 0L;
        long rejectedOrders = 0L;
        long cancelledOrders = 0L;
        long openOrdersCount = 0L;

        long sigLatencySumMs = 0L;
        long sigLatencyCount = 0L;
        long fillLatencySumMs = 0L;
        long fillLatencyCount = 0L;
        long maxFillLatencyMs = 0L;

        BigDecimal slipBpsSum = BigDecimal.ZERO;
        long slipCount = 0L;
        BigDecimal maxSlipBps = BigDecimal.ZERO;
        BigDecimal totalSlippageSettlement = PaperTradingSupport.ZERO_8;
        BigDecimal unfilledOpenNotional = PaperTradingSupport.ZERO_8;

        int page = 0;
        while (true) {
            Page<PaperOrderEntity> orderPage = paperOrderRepository
                .findByPaperTradingSession_Portfolio_IdOrderByCreatedAtUtcDescIdDesc(
                    portfolio.getId(), PageRequest.of(page++, PaperTradingSupport.STREAM_BATCH)
                );
            for (PaperOrderEntity o : orderPage.getContent()) {
                totalOrders++;
                OrderStatus status = o.getStatus();
                if (status == OrderStatus.FILLED) {
                    filledOrders++;
                } else if (status == OrderStatus.PARTIALLY_FILLED) {
                    partiallyFilledOrders++;
                } else if (status == OrderStatus.REJECTED) {
                    rejectedOrders++;
                } else if (status == OrderStatus.CANCELLED || status == OrderStatus.EXPIRED) {
                    cancelledOrders++;
                }

                if (PaperTradingSupport.OPEN_ORDER_STATUSES.contains(status)) {
                    openOrdersCount++;
                    if (o.getRemainingQuantity() != null && o.getRequestedPrice() != null) {
                        unfilledOpenNotional = unfilledOpenNotional.add(
                            o.getRemainingQuantity().multiply(o.getRequestedPrice()).setScale(8, RoundingMode.HALF_UP)
                        );
                    }
                }

                if (o.getSignal() != null && o.getSignal().getCreatedAtUtc() != null && o.getCreatedAtUtc() != null) {
                    long sigMs = Math.max(0L, Duration.between(
                        MappingSupport.preserveUtc(o.getSignal().getCreatedAtUtc()),
                        MappingSupport.preserveUtc(o.getCreatedAtUtc())
                    ).toMillis());
                    sigLatencySumMs += sigMs;
                    sigLatencyCount++;
                }

                int fillPage = 0;
                while (true) {
                    Slice<PaperOrderFillEntity> fills = fillRepository.findByPaperOrder_IdOrderByFilledAtUtcAscIdAsc(
                        o.getId(), PageRequest.of(fillPage++, PaperTradingSupport.STREAM_BATCH)
                    );
                    for (PaperOrderFillEntity f : fills.getContent()) {
                        if (o.getCreatedAtUtc() != null && f.getFilledAtUtc() != null) {
                            long orderToFillMs = Math.max(0L, Duration.between(
                                MappingSupport.preserveUtc(o.getCreatedAtUtc()),
                                MappingSupport.preserveUtc(f.getFilledAtUtc())
                            ).toMillis());
                            fillLatencySumMs += orderToFillMs;
                            fillLatencyCount++;
                            if (orderToFillMs > maxFillLatencyMs) {
                                maxFillLatencyMs = orderToFillMs;
                            }
                        }
                        if (f.getSimulatedSlippageBps() != null) {
                            BigDecimal absSlip = f.getSimulatedSlippageBps().abs();
                            slipBpsSum = slipBpsSum.add(f.getSimulatedSlippageBps());
                            slipCount++;
                            if (absSlip.compareTo(maxSlipBps) > 0) {
                                maxSlipBps = absSlip;
                            }
                        }
                        if (f.getFillPrice() != null && o.getRequestedPrice() != null && f.getFillQty() != null) {
                            BigDecimal diff = f.getFillPrice().subtract(o.getRequestedPrice()).abs();
                            totalSlippageSettlement = totalSlippageSettlement.add(
                                diff.multiply(f.getFillQty()).setScale(8, RoundingMode.HALF_UP)
                            );
                        }
                    }
                    if (!fills.hasNext()) {
                        break;
                    }
                }
            }
            if (!orderPage.hasNext()) {
                break;
            }
        }

        Long avgSigLatency = sigLatencyCount > 0 ? sigLatencySumMs / sigLatencyCount : null;
        Long avgFillLatency = fillLatencyCount > 0 ? fillLatencySumMs / fillLatencyCount : null;
        Long maxFillLatency = fillLatencyCount > 0 ? maxFillLatencyMs : null;

        BigDecimal avgSlipBps = slipCount > 0
            ? slipBpsSum.divide(BigDecimal.valueOf(slipCount), 4, RoundingMode.HALF_UP)
            : BigDecimal.ZERO.setScale(4, RoundingMode.UNNECESSARY);

        BigDecimal partialFillPct = toPct(partiallyFilledOrders, totalOrders);
        BigDecimal rejectionPct = toPct(rejectedOrders, totalOrders);
        BigDecimal cancellationPct = toPct(cancelledOrders, totalOrders);

        return new ExecutionQualityMetricsResponse(
            portfolio.getExternalUuid().toString(),
            currency,
            totalOrders,
            filledOrders,
            partiallyFilledOrders,
            rejectedOrders,
            cancelledOrders,
            openOrdersCount,
            avgSigLatency,
            avgFillLatency,
            maxFillLatency,
            avgSlipBps,
            maxSlipBps.setScale(4, RoundingMode.HALF_UP),
            totalSlippageSettlement.setScale(8, RoundingMode.HALF_UP),
            partialFillPct,
            rejectionPct,
            cancellationPct,
            unfilledOpenNotional.setScale(8, RoundingMode.HALF_UP),
            PaperTradingSupport.SIMULATION_LABEL,
            SIMULATION_DISCLAIMER,
            nowUtc
        );
    }

    private static BigDecimal toPct(long part, long total) {
        if (total <= 0) {
            return BigDecimal.ZERO.setScale(4, RoundingMode.UNNECESSARY);
        }
        return BigDecimal.valueOf(part)
            .multiply(ONE_HUNDRED)
            .divide(BigDecimal.valueOf(total), 4, RoundingMode.HALF_UP);
    }
}
