package com.algoforge.service.marketdata.cache;

import com.algoforge.enums.MarketDataFeedState;
import com.algoforge.enums.StrategyTimeframe;
import com.algoforge.service.marketdata.delta.DeltaIndiaApiDtos.DeltaCandleBar;
import com.algoforge.service.marketdata.delta.DeltaIndiaApiDtos.DeltaTickerSnapshot;
import java.time.Instant;
import java.util.Optional;

/**
 * Bounded hot-snapshot cache interface with monotonic timestamp guards and explicit Redis
 * degraded-mode observability.
 */
public interface MarketDataSnapshotCache {

    enum CacheWriteResult {
        UPDATED,
        SKIPPED_DUPLICATE,
        SKIPPED_OUT_OF_ORDER
    }

    record CachedTickerEntry(
        DeltaTickerSnapshot snapshot,
        MarketDataFeedState feedState,
        boolean stale,
        String source,
        Instant expiresAtUtc
    ) {
    }

    record CachedCandleEntry(
        DeltaCandleBar bar,
        boolean closed,
        String source,
        Instant ingestedAtUtc
    ) {
    }

    record CacheHealthSnapshot(
        boolean redisEnabled,
        boolean redisHealthy,
        String cacheMode,
        String detail
    ) {
    }

    CacheWriteResult putTickerSnapshot(
        DeltaTickerSnapshot snapshot,
        MarketDataFeedState feedState,
        String source
    );

    Optional<CachedTickerEntry> getTickerSnapshot(String canonicalSymbol);

    /**
     * Reads strictly from external Redis without returning expired/fallback snapshots (used for
     * TTL verification tests and external diagnostics).
     */
    Optional<CachedTickerEntry> getRedisOnlyTickerSnapshot(String canonicalSymbol);

    void updateFeedState(String canonicalSymbol, MarketDataFeedState feedState, boolean markStale);

    MarketDataFeedState getFeedState(String canonicalSymbol);

    CacheWriteResult putCandleUpdate(DeltaCandleBar bar, boolean closed, String source);

    Optional<CachedCandleEntry> getLatestCandle(String canonicalSymbol, StrategyTimeframe timeframe);

    CacheHealthSnapshot getCacheHealth();
}
