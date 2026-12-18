package com.algoforge.service.marketdata.dto;

import com.algoforge.enums.AssetClass;
import com.algoforge.enums.ContractType;
import com.algoforge.enums.MarketDataChannelType;
import com.algoforge.enums.MarketDataFeedState;
import com.algoforge.enums.MarketDataStreamStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Read-only market-data REST response DTOs using exact {@link BigDecimal} values and UTC
 * {@link Instant} timestamps.
 */
public final class MarketDataDtos {

    private MarketDataDtos() {
    }

    public record MarketInstrumentResponse(
        UUID instrumentUuid,
        String symbol,
        String assetName,
        AssetClass assetClass,
        String exchangeCode,
        String exchangeSymbol,
        Long exchangeProductId,
        ContractType contractType,
        String quoteCurrency,
        String settlementCurrency,
        BigDecimal tickSize,
        BigDecimal contractValue,
        BigDecimal lotSize,
        BigDecimal minOrderQty,
        BigDecimal maxExchangeLeverage,
        String productState,
        String tradingStatus,
        Boolean specVerified,
        Instant lastSyncedAtUtc,
        Boolean executionEnabled
    ) {
    }

    public record MarketTickerResponse(
        String symbol,
        String exchangeSymbol,
        Long exchangeProductId,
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
        Instant ingestedAtUtc,
        String source,
        MarketDataStreamStatus connectionState,
        MarketDataFeedState feedState,
        boolean stale
    ) {
    }

    public record MarketCandleResponse(
        String symbol,
        String exchangeSymbol,
        String timeframe,
        Instant openTimeUtc,
        Instant closeTimeUtc,
        BigDecimal open,
        BigDecimal high,
        BigDecimal low,
        BigDecimal close,
        BigDecimal volume,
        boolean closed,
        String source
    ) {
    }

    public record MarketDataInstrumentSyncItem(
        String symbol,
        String exchangeSymbol,
        Long exchangeProductId,
        boolean synced,
        boolean specVerified,
        String productState,
        String tradingStatus,
        MarketDataStreamStatus streamStatus,
        String detail
    ) {
    }

    public record MarketDataSyncResponse(
        boolean marketDataEnabled,
        Instant syncedAtUtc,
        int verifiedCount,
        int degradedCount,
        List<MarketDataInstrumentSyncItem> instruments
    ) {
    }

    public record MarketDataChannelStatusItem(
        String symbol,
        String exchangeSymbol,
        Long exchangeProductId,
        MarketDataChannelType channelType,
        MarketDataStreamStatus streamStatus,
        MarketDataFeedState feedState,
        boolean specVerified,
        String tradingStatus,
        Instant lastExchangeEventUtc,
        Instant lastIngestedUtc,
        BigDecimal latestPrice,
        BigDecimal latestMarkPrice,
        BigDecimal change24hPct,
        int consecutiveFailures,
        String lastErrorDetail
    ) {
    }

    public record MarketDataStatusResponse(
        boolean enabled,
        boolean liveExecutionEnabled,
        String exchangeCode,
        String overallState,
        Instant checkedAtUtc,
        boolean wsEnabled,
        boolean wsRunning,
        Instant lastWsHeartbeatUtc,
        Instant lastSuccessfulUpdateUtc,
        boolean redisEnabled,
        boolean redisHealthy,
        String cacheMode,
        String cacheDetail,
        List<MarketDataChannelStatusItem> instruments
    ) {
    }
}
