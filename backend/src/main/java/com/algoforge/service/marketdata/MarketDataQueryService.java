package com.algoforge.service.marketdata;

import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.exception.MarketDataUnavailableException;
import com.algoforge.config.MarketDataProperties;
import com.algoforge.entity.ExchangeContractSpecEntity;
import com.algoforge.entity.ExchangeEntity;
import com.algoforge.entity.MarketDataStreamStateEntity;
import com.algoforge.enums.MarketDataChannelType;
import com.algoforge.enums.MarketDataFeedState;
import com.algoforge.enums.MarketDataStreamStatus;
import com.algoforge.enums.StrategyTimeframe;
import com.algoforge.repository.ExchangeContractSpecRepository;
import com.algoforge.repository.ExchangeRepository;
import com.algoforge.repository.MarketDataStreamStateRepository;
import com.algoforge.service.marketdata.MarketDataInstrumentCatalog.ApprovedInstrumentSpec;
import com.algoforge.service.marketdata.cache.MarketDataSnapshotCache;
import com.algoforge.service.marketdata.cache.MarketDataSnapshotCache.CacheHealthSnapshot;
import com.algoforge.service.marketdata.cache.MarketDataSnapshotCache.CachedTickerEntry;
import com.algoforge.service.marketdata.delta.DeltaIndiaApiDtos.DeltaCandleBar;
import com.algoforge.service.marketdata.delta.DeltaIndiaApiDtos.DeltaTickerSnapshot;
import com.algoforge.service.marketdata.delta.DeltaIndiaPublicRestClient;
import com.algoforge.service.marketdata.dto.MarketDataDtos.MarketCandleResponse;
import com.algoforge.service.marketdata.dto.MarketDataDtos.MarketDataChannelStatusItem;
import com.algoforge.service.marketdata.dto.MarketDataDtos.MarketDataStatusResponse;
import com.algoforge.service.marketdata.dto.MarketDataDtos.MarketInstrumentResponse;
import com.algoforge.service.marketdata.dto.MarketDataDtos.MarketTickerResponse;
import com.algoforge.service.marketdata.ws.DeltaPublicWebSocketLifecycleManager;
import com.algoforge.service.marketdata.ws.DeltaPublicWebSocketLifecycleManager.WebSocketEngineStatusSnapshot;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Read-only application service powering {@code /api/v1/market-data/**} endpoints for approved
 * instruments ({@code BTC}, {@code ETH}, {@code PAXG}). Resolves snapshots via hot cache (Redis or
 * bounded degraded fallback), WebSocket stream state, and explicit REST fallback without ever
 * fabricating market data.
 */
@Service
public class MarketDataQueryService {

    private static final int MAX_ERROR_DETAIL_LEN = 250;

    private final MarketDataProperties properties;
    private final DeltaIndiaPublicRestClient deltaRestClient;
    private final MarketDataInstrumentRegistryService registryService;
    private final MarketDataSnapshotCache snapshotCache;
    private final DeltaPublicWebSocketLifecycleManager wsLifecycleManager;
    private final ExchangeRepository exchangeRepository;
    private final ExchangeContractSpecRepository contractSpecRepository;
    private final MarketDataStreamStateRepository streamStateRepository;
    private final TransactionTemplate transactionTemplate;

    public MarketDataQueryService(
        MarketDataProperties properties,
        DeltaIndiaPublicRestClient deltaRestClient,
        MarketDataInstrumentRegistryService registryService,
        MarketDataSnapshotCache snapshotCache,
        DeltaPublicWebSocketLifecycleManager wsLifecycleManager,
        ExchangeRepository exchangeRepository,
        ExchangeContractSpecRepository contractSpecRepository,
        MarketDataStreamStateRepository streamStateRepository,
        TransactionTemplate transactionTemplate
    ) {
        this.properties = Objects.requireNonNull(properties);
        this.deltaRestClient = Objects.requireNonNull(deltaRestClient);
        this.registryService = Objects.requireNonNull(registryService);
        this.snapshotCache = Objects.requireNonNull(snapshotCache);
        this.wsLifecycleManager = Objects.requireNonNull(wsLifecycleManager);
        this.exchangeRepository = Objects.requireNonNull(exchangeRepository);
        this.contractSpecRepository = Objects.requireNonNull(contractSpecRepository);
        this.streamStateRepository = Objects.requireNonNull(streamStateRepository);
        this.transactionTemplate = Objects.requireNonNull(transactionTemplate);
    }

    @Transactional(readOnly = true)
    public MarketDataStatusResponse getMarketDataStatus() {
        Instant now = Instant.now();
        boolean mdEnabled = properties.getDeltaIndia().isEnabled();
        WebSocketEngineStatusSnapshot wsStatus = wsLifecycleManager.getStatusSnapshot();
        CacheHealthSnapshot cacheHealth = snapshotCache.getCacheHealth();

        ExchangeEntity deltaExchange = exchangeRepository.findByExchangeCode(
            MarketDataInstrumentCatalog.EXCHANGE_CODE_DELTA_INDIA
        ).orElse(null);

        List<ExchangeContractSpecEntity> specs = contractSpecRepository.findActiveSpecsForExchangeAndSymbols(
            MarketDataInstrumentCatalog.EXCHANGE_CODE_DELTA_INDIA,
            MarketDataInstrumentCatalog.approvedCanonicalSymbols()
        );
        Map<String, ExchangeContractSpecEntity> specBySymbol = new HashMap<>();
        for (ExchangeContractSpecEntity spec : specs) {
            specBySymbol.putIfAbsent(spec.getInstrument().getSymbol(), spec);
        }

        Map<String, MarketDataStreamStateEntity> stateBySymbol = new HashMap<>();
        MarketDataChannelType preferredChannel = wsStatus.running()
            ? MarketDataChannelType.WEBSOCKET_PUBLIC
            : MarketDataChannelType.REST;
        for (MarketDataStreamStateEntity state : streamStateRepository.findByExchangeCodeAndChannelType(
            MarketDataInstrumentCatalog.EXCHANGE_CODE_DELTA_INDIA,
            preferredChannel
        )) {
            if (MarketDataInstrumentCatalog.CHANNEL_SCOPE_ALL.equals(state.getTimeframeCode())) {
                stateBySymbol.putIfAbsent(state.getInstrument().getSymbol(), state);
            }
        }
        if (stateBySymbol.isEmpty() && preferredChannel == MarketDataChannelType.WEBSOCKET_PUBLIC) {
            for (MarketDataStreamStateEntity state : streamStateRepository.findByExchangeCodeAndChannelType(
                MarketDataInstrumentCatalog.EXCHANGE_CODE_DELTA_INDIA,
                MarketDataChannelType.REST
            )) {
                if (MarketDataInstrumentCatalog.CHANNEL_SCOPE_ALL.equals(state.getTimeframeCode())) {
                    stateBySymbol.putIfAbsent(state.getInstrument().getSymbol(), state);
                }
            }
        }

        Instant latestSuccessfulUpdate = wsStatus.lastSuccessfulUpdateUtc();
        List<MarketDataChannelStatusItem> items = new ArrayList<>();
        for (ApprovedInstrumentSpec approved : MarketDataInstrumentCatalog.allApproved()) {
            ExchangeContractSpecEntity spec = specBySymbol.get(approved.canonicalSymbol());
            MarketDataStreamStateEntity dbState = stateBySymbol.get(approved.canonicalSymbol());
            Optional<CachedTickerEntry> cachedOpt = snapshotCache.getTickerSnapshot(approved.canonicalSymbol());

            MarketDataStreamStatus streamStatus = dbState != null
                ? dbState.getStreamStatus()
                : MarketDataStreamStatus.DISCONNECTED;
            if (mdEnabled
                && streamStatus == MarketDataStreamStatus.CONNECTED
                && dbState.getLastExchangeEventUtc() != null
                && Duration.between(dbState.getLastExchangeEventUtc(), now).getSeconds()
                    > properties.getDeltaIndia().getTickerStaleThresholdSeconds()) {
                streamStatus = MarketDataStreamStatus.STALE;
            }

            MarketDataFeedState feedState = resolveInstrumentFeedState(
                mdEnabled,
                wsStatus,
                cachedOpt.orElse(null),
                streamStatus
            );

            Instant lastExchangeEvent = cachedOpt.map(c -> c.snapshot().exchangeTimestampUtc())
                .orElse(dbState != null ? dbState.getLastExchangeEventUtc() : null);
            Instant lastIngested = cachedOpt.map(c -> c.snapshot().ingestedAtUtc())
                .orElse(dbState != null ? dbState.getLastIngestedUtc() : null);
            if (lastIngested != null
                && (latestSuccessfulUpdate == null || lastIngested.isAfter(latestSuccessfulUpdate))) {
                latestSuccessfulUpdate = lastIngested;
            }

            items.add(new MarketDataChannelStatusItem(
                approved.canonicalSymbol(),
                approved.exchangeSymbol(),
                approved.deltaProductId(),
                wsStatus.running() ? MarketDataChannelType.WEBSOCKET_PUBLIC : MarketDataChannelType.REST,
                streamStatus,
                feedState,
                spec != null && Boolean.TRUE.equals(spec.getSpecVerified()),
                spec != null ? spec.getTradingStatus() : null,
                lastExchangeEvent,
                lastIngested,
                cachedOpt.map(c -> c.snapshot().lastPrice()).orElse(dbState != null ? dbState.getLatestPrice() : null),
                cachedOpt.map(c -> c.snapshot().markPrice()).orElse(dbState != null ? dbState.getLatestMarkPrice() : null),
                cachedOpt.map(c -> c.snapshot().change24hPct()).orElse(dbState != null ? dbState.getChange24hPct() : null),
                dbState != null && dbState.getConsecutiveFailures() != null ? dbState.getConsecutiveFailures() : 0,
                dbState != null ? dbState.getLastErrorDetail() : wsStatus.lastErrorDetail()
            ));
        }

        String overallState = resolveOverallState(mdEnabled, wsStatus, items);
        return new MarketDataStatusResponse(
            mdEnabled,
            deltaExchange != null && Boolean.TRUE.equals(deltaExchange.getIsActive()),
            MarketDataInstrumentCatalog.EXCHANGE_CODE_DELTA_INDIA,
            overallState,
            now,
            wsStatus.enabled(),
            wsStatus.running(),
            wsStatus.lastServerHeartbeatUtc(),
            latestSuccessfulUpdate,
            cacheHealth.redisEnabled(),
            cacheHealth.redisHealthy(),
            cacheHealth.cacheMode(),
            cacheHealth.detail(),
            List.copyOf(items)
        );
    }

    @Transactional(readOnly = true)
    public List<MarketInstrumentResponse> getSupportedInstruments() {
        return registryService.getSupportedInstruments();
    }

    @Transactional(readOnly = true)
    public MarketInstrumentResponse getSupportedInstrument(String symbol) {
        return registryService.getSupportedInstrument(symbol);
    }

    /**
     * Returns latest cached/persisted state for all three approved instruments ({@code BTC},
     * {@code ETH}, {@code PAXG}) without fabricating values when disconnected or stale.
     */
    @Transactional(readOnly = true)
    public List<MarketTickerResponse> getAllLatestTickers() {
        boolean mdEnabled = properties.getDeltaIndia().isEnabled();
        WebSocketEngineStatusSnapshot wsStatus = wsLifecycleManager.getStatusSnapshot();
        List<MarketTickerResponse> responses = new ArrayList<>(MarketDataInstrumentCatalog.allApproved().size());

        for (ApprovedInstrumentSpec approved : MarketDataInstrumentCatalog.allApproved()) {
            Optional<CachedTickerEntry> cachedOpt = snapshotCache.getTickerSnapshot(approved.canonicalSymbol());
            if (cachedOpt.isPresent()) {
                responses.add(toTickerResponse(approved, cachedOpt.get()));
            } else {
                MarketDataFeedState feedState = mdEnabled
                    ? (wsStatus.running() ? wsStatus.overallFeedState() : MarketDataFeedState.DISCONNECTED)
                    : MarketDataFeedState.DISCONNECTED;
                MarketDataStreamStatus dbStatus = switch (feedState) {
                    case CONNECTED -> MarketDataStreamStatus.CONNECTED;
                    case RECONNECTING -> MarketDataStreamStatus.CONNECTING;
                    case STALE -> MarketDataStreamStatus.STALE;
                    case DEGRADED, UNAVAILABLE -> MarketDataStreamStatus.DEGRADED;
                    case DISCONNECTED -> MarketDataStreamStatus.DISCONNECTED;
                };
                responses.add(new MarketTickerResponse(
                    approved.canonicalSymbol(),
                    approved.exchangeSymbol(),
                    approved.deltaProductId(),
                    approved.quoteCurrency(),
                    null, null, null, null, null, null, null, null, null, null, null, null,
                    null, null,
                    "NONE",
                    dbStatus,
                    feedState,
                    false
                ));
            }
        }
        return List.copyOf(responses);
    }

    public MarketTickerResponse getLiveTicker(String rawSymbol) {
        ApprovedInstrumentSpec approved = MarketDataInstrumentCatalog.requireApprovedSymbol(rawSymbol);
        Optional<CachedTickerEntry> cachedOpt = snapshotCache.getTickerSnapshot(approved.canonicalSymbol());
        if (cachedOpt.isPresent() && !cachedOpt.get().stale()) {
            return toTickerResponse(approved, cachedOpt.get());
        }

        if (!properties.getDeltaIndia().isEnabled()) {
            if (cachedOpt.isPresent()) {
                // Preserve stale snapshot with original timestamp truthfully instead of inventing prices
                return toTickerResponse(approved, cachedOpt.get());
            }
            throw new MarketDataUnavailableException(
                "MARKET_DATA_DISABLED",
                "Delta Exchange India read-only market-data integration is currently disabled."
            );
        }

        try {
            DeltaTickerSnapshot snapshot = deltaRestClient.fetchTicker(approved.canonicalSymbol());
            snapshotCache.putTickerSnapshot(snapshot, MarketDataFeedState.CONNECTED, MarketDataInstrumentCatalog.DATA_SOURCE_DELTA_INDIA_REST);
            recordTickerSuccess(approved, snapshot);
            boolean stale = Duration.between(snapshot.exchangeTimestampUtc(), Instant.now()).getSeconds()
                > properties.getDeltaIndia().getTickerStaleThresholdSeconds();
            MarketDataFeedState feedState = stale ? MarketDataFeedState.STALE : MarketDataFeedState.CONNECTED;
            return new MarketTickerResponse(
                approved.canonicalSymbol(),
                approved.exchangeSymbol(),
                approved.deltaProductId(),
                snapshot.quoteCurrency(),
                snapshot.lastPrice(),
                snapshot.markPrice(),
                snapshot.spotPrice(),
                snapshot.bestBid(),
                snapshot.bestAsk(),
                snapshot.high24h(),
                snapshot.low24h(),
                snapshot.change24hPct(),
                snapshot.volume24h(),
                snapshot.turnoverUsd24h(),
                snapshot.openInterest(),
                snapshot.fundingRate(),
                snapshot.exchangeTimestampUtc(),
                snapshot.ingestedAtUtc(),
                MarketDataInstrumentCatalog.DATA_SOURCE_DELTA_INDIA_REST,
                stale ? MarketDataStreamStatus.STALE : MarketDataStreamStatus.CONNECTED,
                feedState,
                stale
            );
        } catch (MarketDataUnavailableException ex) {
            if (!"MARKET_DATA_DISABLED".equals(ex.getErrorCode())) {
                recordTickerFailure(approved, ex);
            }
            if (cachedOpt.isPresent()) {
                return toTickerResponse(approved, cachedOpt.get());
            }
            throw ex;
        }
    }

    public List<MarketCandleResponse> getCandles(
        String rawSymbol,
        String rawTimeframe,
        Instant fromUtc,
        Instant toUtc,
        int limit
    ) {
        ApprovedInstrumentSpec approved = MarketDataInstrumentCatalog.requireApprovedSymbol(rawSymbol);
        StrategyTimeframe timeframe = parseTimeframe(rawTimeframe);
        Instant effectiveTo = toUtc != null ? toUtc : Instant.now();
        long stepSeconds = MarketDataInstrumentCatalog.durationSeconds(timeframe);
        Instant effectiveFrom = fromUtc != null
            ? fromUtc
            : effectiveTo.minusSeconds(stepSeconds * Math.min(limit, DeltaIndiaPublicRestClient.MAX_CANDLES_PER_REST_CALL));

        List<DeltaCandleBar> bars = deltaRestClient.fetchHistoricalCandles(
            approved.canonicalSymbol(),
            timeframe,
            effectiveFrom,
            effectiveTo
        );

        Instant now = Instant.now();
        int boundedLimit = Math.max(1, Math.min(limit, DeltaIndiaPublicRestClient.MAX_CANDLES_PER_REST_CALL));
        int startIndex = Math.max(0, bars.size() - boundedLimit);
        List<MarketCandleResponse> result = new ArrayList<>(bars.size() - startIndex);
        for (int i = startIndex; i < bars.size(); i++) {
            DeltaCandleBar bar = bars.get(i);
            boolean closed = !bar.closeTimeUtc().isAfter(now);
            result.add(new MarketCandleResponse(
                bar.canonicalSymbol(),
                bar.exchangeSymbol(),
                timeframe.getCode(),
                bar.openTimeUtc(),
                bar.closeTimeUtc(),
                bar.open(),
                bar.high(),
                bar.low(),
                bar.close(),
                bar.volume(),
                closed,
                MarketDataInstrumentCatalog.DATA_SOURCE_DELTA_INDIA_REST
            ));
        }
        return List.copyOf(result);
    }

    private static MarketTickerResponse toTickerResponse(
        ApprovedInstrumentSpec approved,
        CachedTickerEntry entry
    ) {
        DeltaTickerSnapshot s = entry.snapshot();
        MarketDataStreamStatus legacyConnState = switch (entry.feedState()) {
            case CONNECTED -> MarketDataStreamStatus.CONNECTED;
            case STALE -> MarketDataStreamStatus.STALE;
            case RECONNECTING -> MarketDataStreamStatus.CONNECTING;
            case DEGRADED, UNAVAILABLE -> MarketDataStreamStatus.DEGRADED;
            case DISCONNECTED -> MarketDataStreamStatus.DISCONNECTED;
        };
        return new MarketTickerResponse(
            approved.canonicalSymbol(),
            approved.exchangeSymbol(),
            approved.deltaProductId(),
            s.quoteCurrency(),
            s.lastPrice(),
            s.markPrice(),
            s.spotPrice(),
            s.bestBid(),
            s.bestAsk(),
            s.high24h(),
            s.low24h(),
            s.change24hPct(),
            s.volume24h(),
            s.turnoverUsd24h(),
            s.openInterest(),
            s.fundingRate(),
            s.exchangeTimestampUtc(),
            s.ingestedAtUtc(),
            entry.source(),
            legacyConnState,
            entry.feedState(),
            entry.stale()
        );
    }

    private static MarketDataFeedState resolveInstrumentFeedState(
        boolean mdEnabled,
        WebSocketEngineStatusSnapshot wsStatus,
        CachedTickerEntry cached,
        MarketDataStreamStatus dbStatus
    ) {
        if (!mdEnabled) {
            return cached != null && cached.stale() ? MarketDataFeedState.STALE : MarketDataFeedState.DISCONNECTED;
        }
        if (wsStatus.maintenanceActive()) {
            return MarketDataFeedState.UNAVAILABLE;
        }
        if (cached != null) {
            return cached.feedState();
        }
        if (wsStatus.running()) {
            return wsStatus.overallFeedState();
        }
        return switch (dbStatus) {
            case CONNECTED -> MarketDataFeedState.CONNECTED;
            case STALE -> MarketDataFeedState.STALE;
            case CONNECTING -> MarketDataFeedState.RECONNECTING;
            case DEGRADED -> MarketDataFeedState.DEGRADED;
            case RATE_LIMITED -> MarketDataFeedState.UNAVAILABLE;
            case DISCONNECTED -> MarketDataFeedState.DISCONNECTED;
        };
    }

    private void recordTickerSuccess(ApprovedInstrumentSpec approved, DeltaTickerSnapshot snapshot) {
        transactionTemplate.executeWithoutResult(status -> {
            MarketDataStreamStateEntity state = findRestStreamState(approved.canonicalSymbol());
            if (state == null) {
                return;
            }
            state.setStreamStatus(MarketDataStreamStatus.CONNECTED);
            state.setLastExchangeEventUtc(snapshot.exchangeTimestampUtc());
            state.setLastIngestedUtc(snapshot.ingestedAtUtc());
            state.setLatestPrice(snapshot.lastPrice());
            state.setLatestMarkPrice(snapshot.markPrice());
            state.setChange24hPct(snapshot.change24hPct());
            state.setConsecutiveFailures(0);
            state.setLastErrorDetail(null);
            streamStateRepository.save(state);
        });
    }

    private void recordTickerFailure(ApprovedInstrumentSpec approved, MarketDataUnavailableException ex) {
        transactionTemplate.executeWithoutResult(status -> {
            MarketDataStreamStateEntity state = findRestStreamState(approved.canonicalSymbol());
            if (state == null) {
                return;
            }
            MarketDataStreamStatus nextStatus = "MARKET_DATA_RATE_LIMITED".equals(ex.getErrorCode())
                ? MarketDataStreamStatus.RATE_LIMITED
                : MarketDataStreamStatus.DEGRADED;
            state.setStreamStatus(nextStatus);
            state.setConsecutiveFailures(
                (state.getConsecutiveFailures() != null ? state.getConsecutiveFailures() : 0) + 1
            );
            state.setLastErrorDetail(truncate(ex.getMessage()));
            streamStateRepository.save(state);
        });
    }

    private MarketDataStreamStateEntity findRestStreamState(String canonicalSymbol) {
        return streamStateRepository.findByExchangeCodeAndChannelType(
            MarketDataInstrumentCatalog.EXCHANGE_CODE_DELTA_INDIA,
            MarketDataChannelType.REST
        ).stream()
            .filter(s -> MarketDataInstrumentCatalog.CHANNEL_SCOPE_ALL.equals(s.getTimeframeCode()))
            .filter(s -> canonicalSymbol.equals(s.getInstrument().getSymbol()))
            .findFirst()
            .orElse(null);
    }

    private static StrategyTimeframe parseTimeframe(String rawTimeframe) {
        if (rawTimeframe == null || rawTimeframe.isBlank()) {
            throw new BusinessRuleViolationException(
                "INVALID_TIMEFRAME",
                "Timeframe is required (1m, 5m, 15m, 30m, 1h, 4h, 1d)."
            );
        }
        try {
            return StrategyTimeframe.fromCode(rawTimeframe.trim());
        } catch (IllegalArgumentException ex) {
            throw new BusinessRuleViolationException(
                "INVALID_TIMEFRAME",
                "Unsupported timeframe '" + rawTimeframe + "'. Allowed values: 1m, 5m, 15m, 30m, 1h, 4h, 1d."
            );
        }
    }

    private static String resolveOverallState(
        boolean enabled,
        WebSocketEngineStatusSnapshot wsStatus,
        List<MarketDataChannelStatusItem> items
    ) {
        if (!enabled) {
            return "DISABLED";
        }
        if (wsStatus.maintenanceActive()) {
            return MarketDataFeedState.UNAVAILABLE.name();
        }
        if (wsStatus.running()) {
            if (items.stream().anyMatch(i -> i.feedState() == MarketDataFeedState.UNAVAILABLE)) {
                return MarketDataFeedState.UNAVAILABLE.name();
            }
            if (items.stream().anyMatch(i -> i.feedState() == MarketDataFeedState.STALE)) {
                return MarketDataFeedState.STALE.name();
            }
            return wsStatus.overallFeedState().name();
        }
        if (items.stream().anyMatch(i -> i.streamStatus() == MarketDataStreamStatus.RATE_LIMITED)) {
            return "RATE_LIMITED";
        }
        if (items.stream().anyMatch(i -> i.streamStatus() == MarketDataStreamStatus.DEGRADED)) {
            return "DEGRADED";
        }
        if (items.stream().anyMatch(i -> i.streamStatus() == MarketDataStreamStatus.STALE)) {
            return "STALE";
        }
        if (!items.isEmpty() && items.stream().allMatch(i -> i.streamStatus() == MarketDataStreamStatus.CONNECTED)) {
            return "CONNECTED";
        }
        return "DISCONNECTED";
    }

    private static String truncate(String message) {
        if (message == null || message.isBlank()) {
            return "Market-data upstream request failed.";
        }
        String trimmed = message.trim();
        return trimmed.length() <= MAX_ERROR_DETAIL_LEN ? trimmed : trimmed.substring(0, MAX_ERROR_DETAIL_LEN);
    }
}
