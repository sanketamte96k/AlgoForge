package com.algoforge.service.risk;

import com.algoforge.entity.OutboxEventEntity;
import com.algoforge.entity.PaperPositionEntity;
import com.algoforge.entity.PortfolioEntity;
import com.algoforge.entity.PortfolioSnapshotEntity;
import com.algoforge.entity.PortfolioTransactionEntity;
import com.algoforge.entity.PositionEntity;
import com.algoforge.entity.UnrealizedPnlSnapshotEntity;
import com.algoforge.enums.AccountScope;
import com.algoforge.enums.LivePositionStatus;
import com.algoforge.enums.OutboxPublishStatus;
import com.algoforge.enums.PortfolioTransactionEntryType;
import com.algoforge.enums.PositionStatus;
import com.algoforge.enums.TradeSide;
import com.algoforge.repository.OutboxEventRepository;
import com.algoforge.repository.PaperPositionRepository;
import com.algoforge.repository.PortfolioSnapshotRepository;
import com.algoforge.repository.PortfolioTransactionRepository;
import com.algoforge.repository.PositionRepository;
import com.algoforge.repository.UnrealizedPnlSnapshotRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Bounded, BigDecimal-exact aggregator computing live portfolio equity, IST daily P&amp;L,
 * snapshot-backed peak equity drawdown, open paper/live position exposure (without duplicates),
 * and active concurrent risk reservations.
 */
@Component
final class PortfolioRiskMetricsCalculator {

    static final String AGGREGATE_RISK_RESERVATION = "RISK_RESERVATION";
    static final String EVENT_RISK_ENTRY_RESERVED = "RISK_ENTRY_RESERVED";

    private final PortfolioTransactionRepository transactionRepository;
    private final UnrealizedPnlSnapshotRepository unrealizedSnapshotRepository;
    private final PortfolioSnapshotRepository snapshotRepository;
    private final PaperPositionRepository paperPositionRepository;
    private final PositionRepository positionRepository;
    private final OutboxEventRepository outboxEventRepository;
    private final ObjectMapper objectMapper;

    PortfolioRiskMetricsCalculator(
        PortfolioTransactionRepository transactionRepository,
        UnrealizedPnlSnapshotRepository unrealizedSnapshotRepository,
        PortfolioSnapshotRepository snapshotRepository,
        PaperPositionRepository paperPositionRepository,
        PositionRepository positionRepository,
        OutboxEventRepository outboxEventRepository,
        ObjectMapper objectMapper
    ) {
        this.transactionRepository = transactionRepository;
        this.unrealizedSnapshotRepository = unrealizedSnapshotRepository;
        this.snapshotRepository = snapshotRepository;
        this.paperPositionRepository = paperPositionRepository;
        this.positionRepository = positionRepository;
        this.outboxEventRepository = outboxEventRepository;
        this.objectMapper = objectMapper;
    }

    PortfolioRiskSnapshot computeSnapshot(
        PortfolioEntity portfolio,
        String currency,
        Instant nowUtc
    ) {
        LocalDate istDate = RiskCalculationSupport.istDateOf(nowUtc);
        Instant windowStartUtc = RiskCalculationSupport.istDayStartUtc(istDate);
        Instant windowEndExclusiveUtc = RiskCalculationSupport.istDayEndExclusiveUtc(istDate);

        // 1. Stream full ledger cleanly to derive exact cash, locked margin, and cumulative net capital flows
        BigDecimal cashBalance = RiskCalculationSupport.ZERO_8;
        BigDecimal lockedMargin = RiskCalculationSupport.ZERO_8;
        BigDecimal netCapitalContributed = RiskCalculationSupport.ZERO_8;
        long afterTxId = 0L;
        while (true) {
            Slice<PortfolioTransactionEntity> slice = transactionRepository
                .findByPortfolio_IdAndSettlementCurrencyAndIdGreaterThanOrderByIdAsc(
                    portfolio.getId(), currency, afterTxId, PageRequest.of(0, RiskCalculationSupport.STREAM_BATCH)
                );
            List<PortfolioTransactionEntity> batch = slice.getContent();
            if (batch.isEmpty()) {
                break;
            }
            for (PortfolioTransactionEntity tx : batch) {
                cashBalance = cashBalance.add(tx.getSignedAmountSettlement());
                lockedMargin = lockedMargin.add(tx.getMarginDeltaSettlement());
                PortfolioTransactionEntryType effective =
                    tx.getEntryType() == PortfolioTransactionEntryType.CORRECTION_REVERSAL
                        ? PortfolioTransactionEntryType.valueOf(tx.getReversedEntryType().name())
                        : tx.getEntryType();
                if (effective == PortfolioTransactionEntryType.DEPOSIT
                    || effective == PortfolioTransactionEntryType.WITHDRAWAL) {
                    netCapitalContributed = netCapitalContributed.add(tx.getSignedAmountSettlement());
                }
                afterTxId = tx.getId();
            }
            if (!slice.hasNext()) {
                break;
            }
        }

        // 2. IST window realized + fee + funding + capital flows
        BigDecimal openingCashAtIstStart = transactionRepository
            .findTop1ByPortfolio_IdAndSettlementCurrencyAndOccurredAtUtcLessThanOrderByOccurredAtUtcDescIdDesc(
                portfolio.getId(), currency, windowStartUtc
            )
            .map(PortfolioTransactionEntity::getCashBalanceAfter)
            .orElse(RiskCalculationSupport.ZERO_8);

        BigDecimal realizedGrossToday = RiskCalculationSupport.ZERO_8;
        BigDecimal postedFeesToday = RiskCalculationSupport.ZERO_8;
        BigDecimal postedFundingToday = RiskCalculationSupport.ZERO_8;
        BigDecimal netCapitalFlowsToday = RiskCalculationSupport.ZERO_8;
        afterTxId = 0L;
        while (true) {
            Slice<PortfolioTransactionEntity> slice = transactionRepository
                .findByPortfolio_IdAndSettlementCurrencyAndOccurredAtUtcGreaterThanEqualAndOccurredAtUtcLessThanAndIdGreaterThanOrderByIdAsc(
                    portfolio.getId(), currency, windowStartUtc, windowEndExclusiveUtc, afterTxId,
                    PageRequest.of(0, RiskCalculationSupport.STREAM_BATCH)
                );
            List<PortfolioTransactionEntity> batch = slice.getContent();
            if (batch.isEmpty()) {
                break;
            }
            for (PortfolioTransactionEntity tx : batch) {
                PortfolioTransactionEntryType effective =
                    tx.getEntryType() == PortfolioTransactionEntryType.CORRECTION_REVERSAL
                        ? PortfolioTransactionEntryType.valueOf(tx.getReversedEntryType().name())
                        : tx.getEntryType();
                switch (effective) {
                    case DEPOSIT, WITHDRAWAL -> netCapitalFlowsToday = netCapitalFlowsToday.add(tx.getSignedAmountSettlement());
                    case REALIZED_GROSS_PNL -> realizedGrossToday = realizedGrossToday.add(tx.getSignedAmountSettlement());
                    case FEE -> postedFeesToday = postedFeesToday.add(tx.getSignedAmountSettlement().negate());
                    case FUNDING -> postedFundingToday = postedFundingToday.add(tx.getSignedAmountSettlement());
                    default -> { }
                }
                afterTxId = tx.getId();
            }
            if (!slice.hasNext()) {
                break;
            }
        }

        BigDecimal ueSod = sumLatestUnrealizedGrossAsOf(portfolio.getId(), currency, windowStartUtc);
        BigDecimal ueEod = sumLatestUnrealizedGrossAsOf(portfolio.getId(), currency, nowUtc);
        BigDecimal ueDelta = ueEod.subtract(ueSod);
        // Phase 16.2 approved DailyNetPnl formula: RealizedGross + (UE_EOD - UE_SOD) - PostedFees + PostedFundingSigned
        BigDecimal dailyNetPnl = realizedGrossToday.add(ueDelta).subtract(postedFeesToday).add(postedFundingToday)
            .setScale(8, RoundingMode.UNNECESSARY);

        // Current equity combines ledger cash (already includes cumulative realized net P&L) + latest unrealized gross (no double count)
        BigDecimal currentEquity = cashBalance.add(ueEod).setScale(8, RoundingMode.UNNECESSARY);

        BigDecimal dayOpeningEquityBasis = openingCashAtIstStart.add(ueSod);
        if (dayOpeningEquityBasis.compareTo(BigDecimal.ZERO) <= 0 && netCapitalFlowsToday.compareTo(BigDecimal.ZERO) > 0) {
            dayOpeningEquityBasis = netCapitalFlowsToday;
        }

        BigDecimal dailyLossPct = RiskCalculationSupport.ZERO_4;
        if (dailyNetPnl.compareTo(BigDecimal.ZERO) < 0 && dayOpeningEquityBasis.compareTo(BigDecimal.ZERO) > 0) {
            dailyLossPct = RiskCalculationSupport.pctOf(dailyNetPnl.negate(), dayOpeningEquityBasis);
        }

        // 3. Peak equity reference from bounded portfolio_snapshots scan (never fabricate snapshots)
        BigDecimal maxSnapshotEquity = null;
        long afterSnapId = 0L;
        while (true) {
            Slice<PortfolioSnapshotEntity> slice = snapshotRepository
                .findByPortfolio_IdAndIdGreaterThanOrderByIdAsc(
                    portfolio.getId(), afterSnapId, PageRequest.of(0, RiskCalculationSupport.STREAM_BATCH)
                );
            List<PortfolioSnapshotEntity> batch = slice.getContent();
            if (batch.isEmpty()) {
                break;
            }
            for (PortfolioSnapshotEntity snap : batch) {
                BigDecimal eq = snap.getTotalEquityReporting();
                if (eq != null && (maxSnapshotEquity == null || eq.compareTo(maxSnapshotEquity) > 0)) {
                    maxSnapshotEquity = eq;
                }
                afterSnapId = snap.getId();
            }
            if (!slice.hasNext()) {
                break;
            }
        }

        BigDecimal peakEquityReference;
        String peakEquitySource;
        if (maxSnapshotEquity != null) {
            peakEquityReference = maxSnapshotEquity.compareTo(currentEquity) >= 0 ? maxSnapshotEquity : currentEquity;
            peakEquitySource = "PORTFOLIO_SNAPSHOTS";
        } else if (netCapitalContributed.compareTo(currentEquity) > 0) {
            peakEquityReference = netCapitalContributed;
            peakEquitySource = "CAPITAL_BASIS_FALLBACK_NO_SNAPSHOTS";
        } else {
            peakEquityReference = currentEquity;
            peakEquitySource = "INSUFFICIENT_SNAPSHOT_HISTORY";
        }

        BigDecimal drawdownPct = RiskCalculationSupport.ZERO_4;
        if (peakEquityReference.compareTo(BigDecimal.ZERO) > 0
            && peakEquityReference.compareTo(currentEquity) > 0) {
            drawdownPct = RiskCalculationSupport.pctOf(
                peakEquityReference.subtract(currentEquity),
                peakEquityReference
            );
        }

        // 4. Open position exposure separated cleanly by PAPER vs LIVE & deduplicated by position id
        PositionExposureBreakdown posExposure = computeOpenPositionExposure(portfolio);

        // 5. Active concurrent PENDING reservations from outbox_events
        ReservationAggregation reservations = computeActiveReservations(portfolio.getId(), nowUtc);

        return new PortfolioRiskSnapshot(
            istDate,
            cashBalance.setScale(8, RoundingMode.UNNECESSARY),
            lockedMargin.setScale(8, RoundingMode.UNNECESSARY),
            ueEod.setScale(8, RoundingMode.UNNECESSARY),
            currentEquity,
            peakEquityReference.setScale(8, RoundingMode.UNNECESSARY),
            peakEquitySource,
            drawdownPct,
            dailyNetPnl,
            dailyLossPct,
            posExposure.openPositionsCount(),
            posExposure.grossNotional(),
            posExposure.netSignedNotional(),
            posExposure.notionalByInstrumentId(),
            posExposure.openCountByStrategyVersionId(),
            posExposure.notionalByStrategyVersionId(),
            posExposure.btcEthNotional(),
            reservations.reservedCount(),
            reservations.reservedMargin(),
            reservations.reservedNotional(),
            reservations.reservedNotionalByInstrumentId(),
            reservations.reservedBtcEthNotional(),
            reservations.reservedCountByStrategyVersionId(),
            reservations.reservedNotionalByStrategyVersionId(),
            reservations.latestReservationAtByStrategyInstrument()
        );
    }

    private BigDecimal sumLatestUnrealizedGrossAsOf(Long portfolioId, String currency, Instant asOfUtc) {
        Set<String> seenKeys = new HashSet<>();
        BigDecimal total = RiskCalculationSupport.ZERO_8;
        int pageIdx = 0;
        while (true) {
            Slice<UnrealizedPnlSnapshotEntity> slice = unrealizedSnapshotRepository
                .findByPortfolio_IdAndSettlementCurrencyAndCapturedAtUtcLessThanEqualOrderByCapturedAtUtcDescIdDesc(
                    portfolioId, currency, asOfUtc, PageRequest.of(pageIdx++, RiskCalculationSupport.STREAM_BATCH)
                );
            for (UnrealizedPnlSnapshotEntity snap : slice.getContent()) {
                String key;
                if (snap.getPosition() != null) {
                    key = "L:" + snap.getPosition().getId();
                } else if (snap.getPaperPosition() != null) {
                    key = "P:" + snap.getPaperPosition().getId();
                } else {
                    continue;
                }
                if (seenKeys.add(key)) {
                    total = total.add(snap.getUnrealizedGrossPnl());
                }
            }
            if (!slice.hasNext()) {
                break;
            }
        }
        return total;
    }

    private PositionExposureBreakdown computeOpenPositionExposure(PortfolioEntity portfolio) {
        Set<Long> seenIds = new HashSet<>();
        BigDecimal gross = RiskCalculationSupport.ZERO_8;
        BigDecimal netSigned = RiskCalculationSupport.ZERO_8;
        BigDecimal btcEth = RiskCalculationSupport.ZERO_8;
        Map<Long, BigDecimal> byInstrument = new HashMap<>();
        Map<Long, Integer> countByStrategy = new HashMap<>();
        Map<Long, BigDecimal> byStrategy = new HashMap<>();

        int pageIdx = 0;
        if (portfolio.getAccountScope() == AccountScope.PAPER) {
            while (true) {
                Page<PaperPositionEntity> page = paperPositionRepository
                    .findByPortfolio_IdAndStatusOrderByOpenedAtUtcDescIdDesc(
                        portfolio.getId(), PositionStatus.OPEN, PageRequest.of(pageIdx++, RiskCalculationSupport.STREAM_BATCH)
                    );
                for (PaperPositionEntity pos : page.getContent()) {
                    if (!seenIds.add(pos.getId())) {
                        continue;
                    }
                    BigDecimal notional = pos.getQuantity().multiply(pos.getMarkPrice()).setScale(8, RoundingMode.HALF_UP);
                    gross = gross.add(notional);
                    netSigned = netSigned.add(pos.getDirection() == TradeSide.LONG ? notional : notional.negate());
                    Long instId = pos.getInstrument().getId();
                    byInstrument.merge(instId, notional, BigDecimal::add);
                    if (RiskCalculationSupport.isBtcOrEthSymbol(pos.getInstrument().getSymbol())) {
                        btcEth = btcEth.add(notional);
                    }
                    Long svId = pos.getStrategyVersion().getId();
                    countByStrategy.merge(svId, 1, Integer::sum);
                    byStrategy.merge(svId, notional, BigDecimal::add);
                }
                if (!page.hasNext()) {
                    break;
                }
            }
        } else {
            while (true) {
                Page<PositionEntity> page = positionRepository
                    .findByPortfolio_IdOrderByOpenedAtUtcDescIdDesc(
                        portfolio.getId(), PageRequest.of(pageIdx++, RiskCalculationSupport.STREAM_BATCH)
                    );
                for (PositionEntity pos : page.getContent()) {
                    if (pos.getStatus() != LivePositionStatus.OPEN || !seenIds.add(pos.getId())) {
                        continue;
                    }
                    BigDecimal notional = pos.getOpenQuantity()
                        .multiply(pos.getCurrentMarkPrice())
                        .multiply(pos.getContractMultiplier())
                        .setScale(8, RoundingMode.HALF_UP);
                    gross = gross.add(notional);
                    netSigned = netSigned.add(pos.getDirection() == TradeSide.LONG ? notional : notional.negate());
                    Long instId = pos.getInstrument().getId();
                    byInstrument.merge(instId, notional, BigDecimal::add);
                    if (RiskCalculationSupport.isBtcOrEthSymbol(pos.getInstrument().getSymbol())) {
                        btcEth = btcEth.add(notional);
                    }
                    Long svId = pos.getStrategyVersion().getId();
                    countByStrategy.merge(svId, 1, Integer::sum);
                    byStrategy.merge(svId, notional, BigDecimal::add);
                }
                if (!page.hasNext()) {
                    break;
                }
            }
        }

        return new PositionExposureBreakdown(
            seenIds.size(),
            gross.setScale(8, RoundingMode.UNNECESSARY),
            netSigned.setScale(8, RoundingMode.UNNECESSARY),
            byInstrument,
            countByStrategy,
            byStrategy,
            btcEth.setScale(8, RoundingMode.UNNECESSARY)
        );
    }

    private ReservationAggregation computeActiveReservations(Long portfolioId, Instant nowUtc) {
        int count = 0;
        BigDecimal reservedMargin = RiskCalculationSupport.ZERO_8;
        BigDecimal reservedNotional = RiskCalculationSupport.ZERO_8;
        BigDecimal reservedBtcEth = RiskCalculationSupport.ZERO_8;
        Map<Long, BigDecimal> byInstrument = new HashMap<>();
        Map<Long, Integer> countByStrategy = new HashMap<>();
        Map<Long, BigDecimal> byStrategy = new HashMap<>();
        Map<String, Instant> latestByStrategyInstrument = new HashMap<>();

        long afterId = 0L;
        while (true) {
            Slice<OutboxEventEntity> slice = outboxEventRepository
                .findByAggregateTypeAndAggregateIdAndPublishStatusAndIdGreaterThanOrderByIdAsc(
                    AGGREGATE_RISK_RESERVATION,
                    portfolioId,
                    OutboxPublishStatus.PENDING,
                    afterId,
                    PageRequest.of(0, RiskCalculationSupport.STREAM_BATCH)
                );
            List<OutboxEventEntity> batch = slice.getContent();
            if (batch.isEmpty()) {
                break;
            }
            for (OutboxEventEntity oe : batch) {
                afterId = oe.getId();
                if (!EVENT_RISK_ENTRY_RESERVED.equals(oe.getEventType())) {
                    continue;
                }
                try {
                    JsonNode root = objectMapper.readTree(oe.getPayloadJson());
                    String expiresStr = root.path("expiresAtUtc").asString(null);
                    if (expiresStr != null && Instant.parse(expiresStr).isBefore(nowUtc)) {
                        continue;
                    }
                    BigDecimal margin = new BigDecimal(root.path("marginRequired").asString("0"));
                    BigDecimal notional = new BigDecimal(root.path("notional").asString("0"));
                    long instId = root.path("instrumentId").asLong(0L);
                    long svId = root.path("strategyVersionId").asLong(0L);
                    String symbol = root.path("instrumentSymbol").asString("");

                    count++;
                    reservedMargin = reservedMargin.add(margin);
                    reservedNotional = reservedNotional.add(notional);
                    if (instId > 0) {
                        byInstrument.merge(instId, notional, BigDecimal::add);
                    }
                    if (RiskCalculationSupport.isBtcOrEthSymbol(symbol)) {
                        reservedBtcEth = reservedBtcEth.add(notional);
                    }
                    if (svId > 0) {
                        countByStrategy.merge(svId, 1, Integer::sum);
                        byStrategy.merge(svId, notional, BigDecimal::add);
                    }
                    String cooldownKey = svId + ":" + instId;
                    Instant created = oe.getCreatedAtUtc();
                    if (created != null) {
                        latestByStrategyInstrument.merge(cooldownKey, created, (a, b) -> a.isAfter(b) ? a : b);
                    }
                } catch (Exception ignored) {
                    // Skip malformed legacy payloads safely
                }
            }
            if (!slice.hasNext()) {
                break;
            }
        }
        return new ReservationAggregation(
            count,
            reservedMargin,
            reservedNotional,
            byInstrument,
            reservedBtcEth,
            countByStrategy,
            byStrategy,
            latestByStrategyInstrument
        );
    }

    private record PositionExposureBreakdown(
        int openPositionsCount,
        BigDecimal grossNotional,
        BigDecimal netSignedNotional,
        Map<Long, BigDecimal> notionalByInstrumentId,
        Map<Long, Integer> openCountByStrategyVersionId,
        Map<Long, BigDecimal> notionalByStrategyVersionId,
        BigDecimal btcEthNotional
    ) {
    }

    private record ReservationAggregation(
        int reservedCount,
        BigDecimal reservedMargin,
        BigDecimal reservedNotional,
        Map<Long, BigDecimal> reservedNotionalByInstrumentId,
        BigDecimal reservedBtcEthNotional,
        Map<Long, Integer> reservedCountByStrategyVersionId,
        Map<Long, BigDecimal> reservedNotionalByStrategyVersionId,
        Map<String, Instant> latestReservationAtByStrategyInstrument
    ) {
    }

    record PortfolioRiskSnapshot(
        LocalDate istDate,
        BigDecimal cashBalance,
        BigDecimal lockedMargin,
        BigDecimal unrealizedGrossEod,
        BigDecimal currentEquity,
        BigDecimal peakEquityReference,
        String peakEquitySource,
        BigDecimal drawdownPct,
        BigDecimal dailyNetPnlIst,
        BigDecimal dailyLossPct,
        int openPositionsCount,
        BigDecimal grossNotionalExposure,
        BigDecimal netSignedNotionalExposure,
        Map<Long, BigDecimal> positionNotionalByInstrumentId,
        Map<Long, Integer> openPositionCountByStrategyVersionId,
        Map<Long, BigDecimal> positionNotionalByStrategyVersionId,
        BigDecimal btcEthOpenNotional,
        int activeReservationCount,
        BigDecimal activeReservedMargin,
        BigDecimal activeReservedNotional,
        Map<Long, BigDecimal> reservedNotionalByInstrumentId,
        BigDecimal activeReservedBtcEthNotional,
        Map<Long, Integer> reservedCountByStrategyVersionId,
        Map<Long, BigDecimal> reservedNotionalByStrategyVersionId,
        Map<String, Instant> latestReservationAtByStrategyInstrument
    ) {
    }
}
