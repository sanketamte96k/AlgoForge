package com.algoforge.service.marketdata.cache;

import com.algoforge.config.MarketDataProperties;
import com.algoforge.entity.ServiceHealthEventEntity;
import com.algoforge.enums.MarketDataFeedState;
import com.algoforge.enums.ServiceHealthStatus;
import com.algoforge.enums.StrategyTimeframe;
import com.algoforge.repository.ServiceHealthEventRepository;
import com.algoforge.service.marketdata.MarketDataInstrumentCatalog;
import com.algoforge.service.marketdata.delta.DeltaIndiaApiDtos.DeltaCandleBar;
import com.algoforge.service.marketdata.delta.DeltaIndiaApiDtos.DeltaTickerSnapshot;
import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/**
 * Thread-safe, bounded hot snapshot store storing at most the 3 approved ticker entries and 21
 * latest candle bars. Writes atomically to Redis via {@code SET ... EX <ttl>} when Redis is enabled
 * and reachable, and falls back gracefully to a bounded in-memory + MySQL degraded mode otherwise.
 */
@Component
public class ResilientMarketDataSnapshotStore implements MarketDataSnapshotCache {

    private static final Logger log = LoggerFactory.getLogger(ResilientMarketDataSnapshotStore.class);
    private static final String HEALTH_COMPONENT_REDIS = "MARKET_DATA_REDIS";

    private final MarketDataProperties properties;
    private final RedisRespTransport redisTransport;
    private final ObjectMapper objectMapper;
    private final ServiceHealthEventRepository serviceHealthEventRepository;
    private final Clock clock;

    private final Map<String, Object> symbolLocks = Map.of(
        "BTC", new Object(),
        "ETH", new Object(),
        "PAXG", new Object()
    );
    private final ConcurrentHashMap<String, CachedTickerEntry> fallbackTickers = new ConcurrentHashMap<>(4);
    private final ConcurrentHashMap<String, MarketDataFeedState> feedStates = new ConcurrentHashMap<>(4);
    private final ConcurrentHashMap<String, CachedCandleEntry> latestCandles = new ConcurrentHashMap<>(32);
    private final AtomicBoolean redisHealthy = new AtomicBoolean(false);
    private final AtomicReference<String> lastRedisError = new AtomicReference<>("Redis disabled by configuration");
    private final AtomicReference<ServiceHealthStatus> lastRecordedHealthStatus = new AtomicReference<>();
    private final AtomicLong duplicateCount = new AtomicLong();
    private final AtomicLong outOfOrderCount = new AtomicLong();

    @Autowired
    public ResilientMarketDataSnapshotStore(
        MarketDataProperties properties,
        RedisRespTransport redisTransport,
        ObjectMapper objectMapper,
        ServiceHealthEventRepository serviceHealthEventRepository
    ) {
        this(properties, redisTransport, objectMapper, serviceHealthEventRepository, Clock.systemUTC());
    }

    public ResilientMarketDataSnapshotStore(
        MarketDataProperties properties,
        RedisRespTransport redisTransport,
        ObjectMapper objectMapper,
        ServiceHealthEventRepository serviceHealthEventRepository,
        Clock clock
    ) {
        this.properties = Objects.requireNonNull(properties);
        this.redisTransport = Objects.requireNonNull(redisTransport);
        this.objectMapper = Objects.requireNonNull(objectMapper);
        this.serviceHealthEventRepository = serviceHealthEventRepository;
        this.clock = Objects.requireNonNull(clock);
        for (String sym : MarketDataInstrumentCatalog.approvedCanonicalSymbols()) {
            this.feedStates.put(sym, MarketDataFeedState.DISCONNECTED);
        }
    }

    @Override
    public CacheWriteResult putTickerSnapshot(
        DeltaTickerSnapshot snapshot,
        MarketDataFeedState feedState,
        String source
    ) {
        String symbol = MarketDataInstrumentCatalog.requireApprovedSymbol(snapshot.canonicalSymbol()).canonicalSymbol();
        Object lock = symbolLocks.get(symbol);
        synchronized (lock) {
            CachedTickerEntry existing = fallbackTickers.get(symbol);
            if (existing != null) {
                int cmp = snapshot.exchangeTimestampUtc().compareTo(existing.snapshot().exchangeTimestampUtc());
                if (cmp < 0) {
                    outOfOrderCount.incrementAndGet();
                    return CacheWriteResult.SKIPPED_OUT_OF_ORDER;
                }
                if (cmp == 0
                    && existing.feedState() == feedState
                    && existing.snapshot().lastPrice().compareTo(snapshot.lastPrice()) == 0
                    && existing.snapshot().markPrice().compareTo(snapshot.markPrice()) == 0) {
                    duplicateCount.incrementAndGet();
                    return CacheWriteResult.SKIPPED_DUPLICATE;
                }
            }

            long ttlSec = Math.max(1L, properties.getRedis().getTickerTtlSeconds());
            Instant now = clock.instant();
            boolean stale = Duration.between(snapshot.exchangeTimestampUtc(), now).getSeconds()
                > properties.getDeltaIndia().getTickerStaleThresholdSeconds();
            MarketDataFeedState effectiveState = stale && feedState == MarketDataFeedState.CONNECTED
                ? MarketDataFeedState.STALE
                : feedState;

            CachedTickerEntry entry = new CachedTickerEntry(
                snapshot,
                effectiveState,
                stale,
                source,
                now.plusSeconds(ttlSec)
            );
            fallbackTickers.put(symbol, entry);
            feedStates.put(symbol, effectiveState);

            if (properties.getRedis().isEnabled()) {
                writeTickerToRedis(symbol, entry, ttlSec);
            } else {
                markRedisDisabled();
            }
            return CacheWriteResult.UPDATED;
        }
    }

    @Override
    public Optional<CachedTickerEntry> getTickerSnapshot(String canonicalSymbol) {
        String symbol = MarketDataInstrumentCatalog.requireApprovedSymbol(canonicalSymbol).canonicalSymbol();
        Instant now = clock.instant();

        if (properties.getRedis().isEnabled()) {
            try {
                Optional<String> raw = redisTransport.get(tickerKey(symbol));
                markRedisUp();
                if (raw.isPresent()) {
                    CachedTickerEntry parsed = objectMapper.readValue(raw.get(), CachedTickerEntry.class);
                    CachedTickerEntry normalized = applyFreshness(parsed, now);
                    fallbackTickers.put(symbol, normalized);
                    return Optional.of(normalized);
                }
            } catch (IOException | JacksonException ex) {
                markRedisDegraded(ex);
            }
        }

        CachedTickerEntry local = fallbackTickers.get(symbol);
        if (local == null) {
            return Optional.empty();
        }
        CachedTickerEntry normalized = applyFreshness(local, now);
        fallbackTickers.put(symbol, normalized);
        return Optional.of(normalized);
    }

    @Override
    public Optional<CachedTickerEntry> getRedisOnlyTickerSnapshot(String canonicalSymbol) {
        String symbol = MarketDataInstrumentCatalog.requireApprovedSymbol(canonicalSymbol).canonicalSymbol();
        if (!properties.getRedis().isEnabled()) {
            return Optional.empty();
        }
        try {
            Optional<String> raw = redisTransport.get(tickerKey(symbol));
            markRedisUp();
            if (raw.isEmpty()) {
                return Optional.empty();
            }
            CachedTickerEntry parsed = objectMapper.readValue(raw.get(), CachedTickerEntry.class);
            return Optional.of(applyFreshness(parsed, clock.instant()));
        } catch (IOException | JacksonException ex) {
            markRedisDegraded(ex);
            return Optional.empty();
        }
    }

    @Override
    public void updateFeedState(String canonicalSymbol, MarketDataFeedState feedState, boolean markStale) {
        String symbol = MarketDataInstrumentCatalog.requireApprovedSymbol(canonicalSymbol).canonicalSymbol();
        Object lock = symbolLocks.get(symbol);
        synchronized (lock) {
            feedStates.put(symbol, feedState);
            CachedTickerEntry existing = fallbackTickers.get(symbol);
            if (existing != null) {
                CachedTickerEntry updated = new CachedTickerEntry(
                    existing.snapshot(),
                    feedState,
                    markStale || existing.stale() || feedState == MarketDataFeedState.STALE,
                    existing.source(),
                    existing.expiresAtUtc()
                );
                fallbackTickers.put(symbol, updated);
                if (properties.getRedis().isEnabled()) {
                    long ttlSec = Math.max(1L, properties.getRedis().getTickerTtlSeconds());
                    writeTickerToRedis(symbol, updated, ttlSec);
                }
            }
        }
    }

    @Override
    public MarketDataFeedState getFeedState(String canonicalSymbol) {
        String symbol = MarketDataInstrumentCatalog.requireApprovedSymbol(canonicalSymbol).canonicalSymbol();
        return feedStates.getOrDefault(symbol, MarketDataFeedState.DISCONNECTED);
    }

    @Override
    public CacheWriteResult putCandleUpdate(DeltaCandleBar bar, boolean closed, String source) {
        String symbol = MarketDataInstrumentCatalog.requireApprovedSymbol(bar.canonicalSymbol()).canonicalSymbol();
        String key = symbol + ":" + bar.timeframe().getCode();
        Object lock = symbolLocks.get(symbol);
        synchronized (lock) {
            CachedCandleEntry existing = latestCandles.get(key);
            if (existing != null) {
                int timeCmp = bar.openTimeUtc().compareTo(existing.bar().openTimeUtc());
                if (timeCmp < 0) {
                    outOfOrderCount.incrementAndGet();
                    return CacheWriteResult.SKIPPED_OUT_OF_ORDER;
                }
                if (timeCmp == 0 && existing.closed() && !closed) {
                    // Never downgrade an already finalized closed candle with an unfinished frame
                    outOfOrderCount.incrementAndGet();
                    return CacheWriteResult.SKIPPED_OUT_OF_ORDER;
                }
                if (timeCmp == 0
                    && existing.closed() == closed
                    && existing.bar().open().compareTo(bar.open()) == 0
                    && existing.bar().high().compareTo(bar.high()) == 0
                    && existing.bar().low().compareTo(bar.low()) == 0
                    && existing.bar().close().compareTo(bar.close()) == 0
                    && existing.bar().volume().compareTo(bar.volume()) == 0) {
                    duplicateCount.incrementAndGet();
                    return CacheWriteResult.SKIPPED_DUPLICATE;
                }
            }
            latestCandles.put(key, new CachedCandleEntry(bar, closed, source, clock.instant()));
            return CacheWriteResult.UPDATED;
        }
    }

    @Override
    public Optional<CachedCandleEntry> getLatestCandle(String canonicalSymbol, StrategyTimeframe timeframe) {
        String symbol = MarketDataInstrumentCatalog.requireApprovedSymbol(canonicalSymbol).canonicalSymbol();
        return Optional.ofNullable(latestCandles.get(symbol + ":" + timeframe.getCode()));
    }

    @Override
    public CacheHealthSnapshot getCacheHealth() {
        boolean enabled = properties.getRedis().isEnabled();
        if (!enabled) {
            return new CacheHealthSnapshot(
                false,
                false,
                "DEGRADED_IN_MEMORY",
                "Redis cache unavailable/disabled (MARKET_DATA_REDIS_ENABLED=false); using bounded in-memory snapshot fallback"
            );
        }
        if (redisHealthy.get()) {
            return new CacheHealthSnapshot(
                true,
                true,
                "REDIS",
                "Redis snapshot cache connected (" + properties.getRedis().getHost() + ":" + properties.getRedis().getPort() + ")"
            );
        }
        return new CacheHealthSnapshot(
            true,
            false,
            "DEGRADED_IN_MEMORY",
            lastRedisError.get()
        );
    }

    public long getDuplicateCount() {
        return duplicateCount.get();
    }

    public long getOutOfOrderCount() {
        return outOfOrderCount.get();
    }

    private CachedTickerEntry applyFreshness(CachedTickerEntry entry, Instant now) {
        long staleThreshold = properties.getDeltaIndia().getTickerStaleThresholdSeconds();
        boolean ageExceeded = Duration.between(entry.snapshot().exchangeTimestampUtc(), now).getSeconds() > staleThreshold;
        boolean ttlExpired = entry.expiresAtUtc() != null && now.isAfter(entry.expiresAtUtc());
        MarketDataFeedState trackedState = feedStates.getOrDefault(entry.snapshot().canonicalSymbol(), entry.feedState());
        boolean stale = entry.stale() || ageExceeded || ttlExpired || trackedState == MarketDataFeedState.STALE;
        MarketDataFeedState effectiveState = (stale && trackedState == MarketDataFeedState.CONNECTED)
            ? MarketDataFeedState.STALE
            : trackedState;
        return new CachedTickerEntry(
            entry.snapshot(),
            effectiveState,
            stale,
            entry.source(),
            entry.expiresAtUtc()
        );
    }

    private void writeTickerToRedis(String symbol, CachedTickerEntry entry, long ttlSec) {
        try {
            String json = objectMapper.writeValueAsString(entry);
            redisTransport.setEx(tickerKey(symbol), json, ttlSec);
            markRedisUp();
        } catch (IOException | JacksonException ex) {
            markRedisDegraded(ex);
        }
    }

    private String tickerKey(String symbol) {
        return properties.getRedis().getKeyPrefix() + ":ticker:DELTA_INDIA:" + symbol;
    }

    private void markRedisUp() {
        redisHealthy.set(true);
        lastRedisError.set(null);
        recordHealthTransition(ServiceHealthStatus.UP, "Redis market-data snapshot cache reachable");
    }

    private void markRedisDisabled() {
        redisHealthy.set(false);
        lastRedisError.set("Redis cache disabled; using bounded in-memory fallback");
    }

    private void markRedisDegraded(Exception ex) {
        redisHealthy.set(false);
        String msg = "Redis snapshot cache unavailable (" + ex.getClass().getSimpleName() + "); using bounded in-memory fallback";
        lastRedisError.set(msg);
        log.warn("{}", msg);
        recordHealthTransition(ServiceHealthStatus.DEGRADED, msg);
    }

    private void recordHealthTransition(ServiceHealthStatus next, String detail) {
        ServiceHealthStatus prev = lastRecordedHealthStatus.getAndSet(next);
        if (prev == next || serviceHealthEventRepository == null) {
            return;
        }
        try {
            ServiceHealthEventEntity event = new ServiceHealthEventEntity();
            event.setComponentName(HEALTH_COMPONENT_REDIS);
            event.setHealthStatus(next);
            event.setErrorMessage(detail.length() <= 255 ? detail : detail.substring(0, 255));
            event.setCheckedAtUtc(clock.instant());
            serviceHealthEventRepository.save(event);
        } catch (RuntimeException persistenceEx) {
            log.warn("Failed to persist service health transition for {}: {}",
                HEALTH_COMPONENT_REDIS, persistenceEx.getClass().getSimpleName());
        }
    }
}
