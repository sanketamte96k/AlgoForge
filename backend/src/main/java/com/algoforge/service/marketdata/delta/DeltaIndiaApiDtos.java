package com.algoforge.service.marketdata.delta;

import com.algoforge.enums.StrategyTimeframe;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Normalized internal DTOs returned by {@link DeltaIndiaPublicRestClient} from read-only Delta
 * Exchange India public REST APIs. All numeric prices/sizes use {@link BigDecimal} and all
 * timestamps are normalized UTC {@link Instant} values.
 */
public final class DeltaIndiaApiDtos {

    private DeltaIndiaApiDtos() {
    }

    public record DeltaProductSnapshot(
        long productId,
        String exchangeSymbol,
        String contractType,
        String state,
        String tradingStatus,
        String quotingCurrency,
        String settlingCurrency,
        BigDecimal tickSize,
        BigDecimal contractValue,
        BigDecimal initialMarginPct,
        BigDecimal maintenanceMarginPct,
        BigDecimal maxLeverage
    ) {
    }

    public record DeltaTickerSnapshot(
        String canonicalSymbol,
        String exchangeSymbol,
        String quoteCurrency,
        BigDecimal lastPrice,
        BigDecimal markPrice,
        BigDecimal spotPrice,
        BigDecimal bestBid,
        BigDecimal bestAsk,
        BigDecimal high24h,
        BigDecimal low24h,
        BigDecimal change24hPct,
        BigDecimal volume24h,
        BigDecimal turnoverUsd24h,
        BigDecimal openInterest,
        BigDecimal fundingRate,
        Instant exchangeTimestampUtc,
        Instant ingestedAtUtc
    ) {
    }

    public record DeltaCandleBar(
        String canonicalSymbol,
        String exchangeSymbol,
        StrategyTimeframe timeframe,
        Instant openTimeUtc,
        Instant closeTimeUtc,
        BigDecimal open,
        BigDecimal high,
        BigDecimal low,
        BigDecimal close,
        BigDecimal volume
    ) {
    }

    public record DeltaCandleBatchResult(
        List<DeltaCandleBar> validBars,
        int rawCount,
        int rejectedCount,
        boolean upstreamEmpty,
        List<String> rejectionReasons
    ) {
    }
}
