package com.algoforge.service.portfolio;

import com.algoforge.common.exception.ResourceNotFoundException;
import com.algoforge.entity.PortfolioEntity;
import com.algoforge.entity.PortfolioTransactionEntity;
import com.algoforge.entity.UnrealizedPnlSnapshotEntity;
import com.algoforge.enums.DailyPnlDayStatus;
import com.algoforge.enums.PortfolioTransactionEntryType;
import com.algoforge.repository.PortfolioRepository;
import com.algoforge.repository.PortfolioTransactionRepository;
import com.algoforge.repository.UnrealizedPnlSnapshotRepository;
import com.algoforge.service.portfolio.dto.PortfolioDtos.DailyPnlResponse;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Computes Phase 16.2 IST-aligned ({@code 00:00:00 Asia/Kolkata}) Daily Net P&amp;L cleanly from
 * append-only ledger records and deduplicated per-position unrealized snapshots:
 * {@code DailyNetPnl = RealizedGross + (UnrealizedGross_EOD - UnrealizedGross_SOD) - PostedTradingFees + PostedFundingSigned}.
 */
@Service
public class DailyPnlService {

    private static final int SNAPSHOT_STREAM_SIZE = 200;

    private final PortfolioRepository portfolioRepository;
    private final PortfolioTransactionRepository transactionRepository;
    private final UnrealizedPnlSnapshotRepository unrealizedSnapshotRepository;

    public DailyPnlService(
        PortfolioRepository portfolioRepository,
        PortfolioTransactionRepository transactionRepository,
        UnrealizedPnlSnapshotRepository unrealizedSnapshotRepository
    ) {
        this.portfolioRepository = portfolioRepository;
        this.transactionRepository = transactionRepository;
        this.unrealizedSnapshotRepository = unrealizedSnapshotRepository;
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('PORTFOLIO_READ')")
    public DailyPnlResponse computeDailyPnl(
        UUID portfolioUuid,
        LocalDate istDate,
        String rawCurrency,
        Long actorUserId,
        boolean canAuditRead
    ) {
        PortfolioEntity portfolio = portfolioRepository.findByExternalUuid(portfolioUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Portfolio was not found."));
        PortfolioAccountingSupport.enforceReadable(
            portfolio, actorUserId, canAuditRead, "You do not have permission to view this portfolio's P&L."
        );

        String currency = (rawCurrency == null || rawCurrency.isBlank())
            ? portfolio.getReportingCurrency()
            : PortfolioAccountingSupport.normalizeCurrency(rawCurrency);

        Instant windowStartUtc = PortfolioAccountingSupport.istDayStartUtc(istDate);
        Instant windowEndExclusiveUtc = PortfolioAccountingSupport.istDayEndExclusiveUtc(istDate);

        BigDecimal openingCash = transactionRepository
            .findTop1ByPortfolio_IdAndSettlementCurrencyAndOccurredAtUtcLessThanOrderByOccurredAtUtcDescIdDesc(
                portfolio.getId(), currency, windowStartUtc
            )
            .map(PortfolioTransactionEntity::getCashBalanceAfter)
            .orElse(PortfolioAccountingSupport.ZERO_8);

        BigDecimal realizedGross = PortfolioAccountingSupport.ZERO_8;
        BigDecimal postedFees = PortfolioAccountingSupport.ZERO_8;
        BigDecimal postedFunding = PortfolioAccountingSupport.ZERO_8;
        BigDecimal netCapitalFlows = PortfolioAccountingSupport.ZERO_8;
        boolean hasTradingActivity = false;

        long afterId = 0L;
        while (true) {
            Slice<PortfolioTransactionEntity> slice = transactionRepository
                .findByPortfolio_IdAndSettlementCurrencyAndOccurredAtUtcGreaterThanEqualAndOccurredAtUtcLessThanAndIdGreaterThanOrderByIdAsc(
                    portfolio.getId(), currency, windowStartUtc, windowEndExclusiveUtc, afterId,
                    PageRequest.of(0, PortfolioAccountingSupport.LEDGER_STREAM_BATCH)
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
                    case DEPOSIT, WITHDRAWAL -> netCapitalFlows = netCapitalFlows.add(tx.getSignedAmountSettlement());
                    case REALIZED_GROSS_PNL -> {
                        realizedGross = realizedGross.add(tx.getSignedAmountSettlement());
                        hasTradingActivity = true;
                    }
                    case FEE -> {
                        // Cash fee debit (-amt) adds positively to PostedTradingFees; fee reversal (+amt) subtracts cleanly.
                        postedFees = postedFees.add(tx.getSignedAmountSettlement().negate());
                        hasTradingActivity = true;
                    }
                    case FUNDING -> {
                        postedFunding = postedFunding.add(tx.getSignedAmountSettlement());
                        hasTradingActivity = true;
                    }
                    case MARGIN_LOCK, MARGIN_RELEASE -> {
                        // Margin allocations affect locked margin only, never cash balance or DailyNetPnl.
                    }
                    default -> {
                    }
                }
                afterId = tx.getId();
            }
            if (!slice.hasNext()) {
                break;
            }
        }

        BigDecimal unrealizedSod = computeLatestUnrealizedSumAt(portfolio.getId(), currency, windowStartUtc);
        BigDecimal unrealizedEod = computeLatestUnrealizedSumAt(
            portfolio.getId(), currency, windowEndExclusiveUtc.minusNanos(1000)
        );
        BigDecimal unrealizedDelta = unrealizedEod.subtract(unrealizedSod).setScale(8, RoundingMode.UNNECESSARY);

        BigDecimal dailyNetPnl = realizedGross
            .add(unrealizedDelta)
            .subtract(postedFees)
            .add(postedFunding)
            .setScale(8, RoundingMode.UNNECESSARY);

        BigDecimal closingCash = openingCash
            .add(netCapitalFlows)
            .add(realizedGross)
            .subtract(postedFees)
            .add(postedFunding)
            .setScale(8, RoundingMode.UNNECESSARY);

        return new DailyPnlResponse(
            portfolio.getExternalUuid().toString(),
            portfolio.getAccountScope(),
            istDate,
            PortfolioAccountingSupport.IST_ZONE.getId(),
            windowStartUtc,
            windowEndExclusiveUtc,
            currency,
            openingCash.setScale(8, RoundingMode.UNNECESSARY),
            closingCash,
            realizedGross.setScale(8, RoundingMode.UNNECESSARY),
            unrealizedSod,
            unrealizedEod,
            unrealizedDelta,
            postedFees.setScale(8, RoundingMode.UNNECESSARY),
            postedFunding.setScale(8, RoundingMode.UNNECESSARY),
            dailyNetPnl,
            netCapitalFlows.setScale(8, RoundingMode.UNNECESSARY),
            hasTradingActivity ? DailyPnlDayStatus.TRADED : DailyPnlDayStatus.NO_TRADES
        );
    }

    /** Deduplicates multiple intraday snapshots per position so unrealized P&amp;L is never double-counted. */
    private BigDecimal computeLatestUnrealizedSumAt(Long portfolioId, String currency, Instant cutoffUtc) {
        BigDecimal total = PortfolioAccountingSupport.ZERO_8;
        Set<String> seenPositionKeys = new HashSet<>();
        int page = 0;
        while (true) {
            Slice<UnrealizedPnlSnapshotEntity> slice = unrealizedSnapshotRepository
                .findByPortfolio_IdAndSettlementCurrencyAndCapturedAtUtcLessThanEqualOrderByCapturedAtUtcDescIdDesc(
                    portfolioId, currency, cutoffUtc, PageRequest.of(page++, SNAPSHOT_STREAM_SIZE)
                );
            for (UnrealizedPnlSnapshotEntity snap : slice.getContent()) {
                String posKey = snap.getPosition() != null
                    ? "L:" + snap.getPosition().getId()
                    : "P:" + snap.getPaperPosition().getId();
                if (seenPositionKeys.add(posKey)) {
                    total = total.add(snap.getUnrealizedGrossPnl());
                }
            }
            if (!slice.hasNext()) {
                break;
            }
        }
        return total.setScale(8, RoundingMode.UNNECESSARY);
    }
}
