package com.algoforge.service.marketdata.ws;

import com.algoforge.common.exception.MarketDataUnavailableException;
import com.algoforge.config.MarketDataProperties;
import com.algoforge.entity.ExchangeConnectionEventEntity;
import com.algoforge.entity.ExchangeEntity;
import com.algoforge.entity.InstrumentEntity;
import com.algoforge.entity.MarketDataStreamStateEntity;
import com.algoforge.entity.ServiceHealthEventEntity;
import com.algoforge.enums.ExchangeChannelConnectionState;
import com.algoforge.enums.ExchangeChannelType;
import com.algoforge.enums.MarketDataChannelType;
import com.algoforge.enums.MarketDataFeedState;
import com.algoforge.enums.MarketDataStreamStatus;
import com.algoforge.enums.ServiceHealthStatus;
import com.algoforge.repository.ExchangeConnectionEventRepository;
import com.algoforge.repository.ExchangeRepository;
import com.algoforge.repository.InstrumentRepository;
import com.algoforge.repository.MarketDataStreamStateRepository;
import com.algoforge.repository.ServiceHealthEventRepository;
import com.algoforge.service.marketdata.MarketDataInstrumentCatalog;
import com.algoforge.service.marketdata.cache.MarketDataSnapshotCache;
import com.algoforge.service.marketdata.delta.DeltaIndiaApiDtos.DeltaTickerSnapshot;
import com.algoforge.service.marketdata.delta.DeltaIndiaPublicRestClient;
import com.algoforge.service.marketdata.ws.DeltaPublicWebSocketTransport.DeltaWsTransportListener;
import com.algoforge.service.marketdata.ws.DeltaPublicWebSocketTransport.WebSocketSessionHandle;
import com.algoforge.service.marketdata.ws.DeltaWsPayloadNormalizer.DeltaWsFrame;
import jakarta.annotation.PreDestroy;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.DoubleSupplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

/**
 * Manages the read-only public WebSocket lifecycle against Delta Exchange India
 * ({@code wss://public-socket.india.delta.exchange}): duplicate-connection prevention, heartbeat
 * enablement (~30s), 35s connection watchdog, bounded inbound queue, exponential backoff with jitter
 * + cooldown circuit protection, subscription restoration, REST ticker reconciliation on reconnect,
 * stale-data detection, and clean shutdown.
 */
@Service
public class DeltaPublicWebSocketLifecycleManager implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(DeltaPublicWebSocketLifecycleManager.class);
    private static final String COMPONENT_WS = "MARKET_DATA_WS";
    private static final long WATCHDOG_POLL_SECONDS = 5L;
    private static final long DB_TICKER_THROTTLE_SECONDS = 5L;

    private record QueuedPayload(String rawJson, Instant receivedAtUtc) {
    }

    public record WebSocketEngineStatusSnapshot(
        boolean enabled,
        boolean running,
        MarketDataFeedState overallFeedState,
        boolean subscriptionConfirmed,
        boolean maintenanceActive,
        Instant lastInboundFrameUtc,
        Instant lastServerHeartbeatUtc,
        Instant lastSuccessfulUpdateUtc,
        int reconnectAttempt,
        int consecutiveDisconnects,
        long droppedBurstMessages,
        long malformedMessages,
        String lastErrorDetail
    ) {
    }

    private final MarketDataProperties properties;
    private final DeltaPublicWebSocketTransport transport;
    private final DeltaWsPayloadNormalizer normalizer;
    private final MarketDataSnapshotCache snapshotCache;
    private final DeltaIndiaPublicRestClient restClient;
    private final ObjectMapper objectMapper;
    private final ExchangeRepository exchangeRepository;
    private final InstrumentRepository instrumentRepository;
    private final MarketDataStreamStateRepository streamStateRepository;
    private final ExchangeConnectionEventRepository connectionEventRepository;
    private final ServiceHealthEventRepository serviceHealthEventRepository;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;
    private final DoubleSupplier jitterSupplier;

    private final Object lifecycleLock = new Object();
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicBoolean connectionInFlightOrOpen = new AtomicBoolean(false);
    private final AtomicReference<WebSocketSessionHandle> sessionRef = new AtomicReference<>();
    private final AtomicReference<MarketDataFeedState> overallFeedState = new AtomicReference<>(MarketDataFeedState.DISCONNECTED);
    private final AtomicBoolean subscriptionConfirmed = new AtomicBoolean(false);
    private final AtomicBoolean maintenanceActive = new AtomicBoolean(false);
    private final AtomicReference<Instant> lastInboundFrameUtc = new AtomicReference<>();
    private final AtomicReference<Instant> lastServerHeartbeatUtc = new AtomicReference<>();
    private final AtomicReference<Instant> lastSuccessfulUpdateUtc = new AtomicReference<>();
    private final AtomicReference<String> lastErrorDetail = new AtomicReference<>();
    private final AtomicInteger reconnectAttempt = new AtomicInteger(0);
    private final AtomicInteger consecutiveDisconnects = new AtomicInteger(0);
    private final AtomicLong droppedBurstMessages = new AtomicLong(0);
    private final AtomicLong malformedMessages = new AtomicLong(0);
    private final ConcurrentHashMap<String, Instant> lastDbTickPersistAt = new ConcurrentHashMap<>();
    private final AtomicReference<ExchangeChannelConnectionState> lastRecordedConnEvent = new AtomicReference<>();

    private final ArrayBlockingQueue<QueuedPayload> inboundQueue;
    private ScheduledExecutorService scheduler;
    private ExecutorService workerExecutor;
    private volatile ScheduledFuture<?> watchdogTask;
    private volatile ScheduledFuture<?> pendingReconnectTask;

    @Autowired
    public DeltaPublicWebSocketLifecycleManager(
        MarketDataProperties properties,
        DeltaPublicWebSocketTransport transport,
        MarketDataSnapshotCache snapshotCache,
        DeltaIndiaPublicRestClient restClient,
        ObjectMapper objectMapper,
        ExchangeRepository exchangeRepository,
        InstrumentRepository instrumentRepository,
        MarketDataStreamStateRepository streamStateRepository,
        ExchangeConnectionEventRepository connectionEventRepository,
        ServiceHealthEventRepository serviceHealthEventRepository,
        TransactionTemplate transactionTemplate
    ) {
        this(
            properties,
            transport,
            new DeltaWsPayloadNormalizer(objectMapper),
            snapshotCache,
            restClient,
            objectMapper,
            exchangeRepository,
            instrumentRepository,
            streamStateRepository,
            connectionEventRepository,
            serviceHealthEventRepository,
            transactionTemplate,
            Clock.systemUTC(),
            () -> ThreadLocalRandom.current().nextDouble(0.80, 1.20)
        );
    }

    public DeltaPublicWebSocketLifecycleManager(
        MarketDataProperties properties,
        DeltaPublicWebSocketTransport transport,
        DeltaWsPayloadNormalizer normalizer,
        MarketDataSnapshotCache snapshotCache,
        DeltaIndiaPublicRestClient restClient,
        ObjectMapper objectMapper,
        ExchangeRepository exchangeRepository,
        InstrumentRepository instrumentRepository,
        MarketDataStreamStateRepository streamStateRepository,
        ExchangeConnectionEventRepository connectionEventRepository,
        ServiceHealthEventRepository serviceHealthEventRepository,
        TransactionTemplate transactionTemplate,
        Clock clock,
        DoubleSupplier jitterSupplier
    ) {
        this.properties = Objects.requireNonNull(properties);
        this.transport = Objects.requireNonNull(transport);
        this.normalizer = Objects.requireNonNull(normalizer);
        this.snapshotCache = Objects.requireNonNull(snapshotCache);
        this.restClient = restClient;
        this.objectMapper = Objects.requireNonNull(objectMapper);
        this.exchangeRepository = exchangeRepository;
        this.instrumentRepository = instrumentRepository;
        this.streamStateRepository = streamStateRepository;
        this.connectionEventRepository = connectionEventRepository;
        this.serviceHealthEventRepository = serviceHealthEventRepository;
        this.transactionTemplate = transactionTemplate;
        this.clock = Objects.requireNonNull(clock);
        this.jitterSupplier = Objects.requireNonNull(jitterSupplier);
        int queueCap = Math.max(16, properties.getDeltaIndia().getWsInboundQueueCapacity());
        this.inboundQueue = new ArrayBlockingQueue<>(queueCap);
    }

    @Override
    public boolean isAutoStartup() {
        return properties.getDeltaIndia().isEnabled() && properties.getDeltaIndia().isWsEnabled();
    }

    @Override
    public int getPhase() {
        return Integer.MAX_VALUE - 100;
    }

    @Override
    public boolean isRunning() {
        return running.get();
    }

    @Override
    public void start() {
        synchronized (lifecycleLock) {
            if (!properties.getDeltaIndia().isEnabled() || !properties.getDeltaIndia().isWsEnabled()) {
                overallFeedState.set(MarketDataFeedState.DISCONNECTED);
                return;
            }
            if (running.get()) {
                return;
            }
            running.set(true);
            ensureExecutorsStarted();
            startWatchdogLoop();
            connectSynchronized(false);
        }
    }

    @Override
    @PreDestroy
    public void stop() {
        synchronized (lifecycleLock) {
            if (!running.getAndSet(false)) {
                return;
            }
            cancelScheduledTasks();
            closeCurrentSession("graceful shutdown");
            connectionInFlightOrOpen.set(false);
            subscriptionConfirmed.set(false);
            overallFeedState.set(MarketDataFeedState.DISCONNECTED);
            for (String symbol : MarketDataInstrumentCatalog.approvedCanonicalSymbols()) {
                snapshotCache.updateFeedState(symbol, MarketDataFeedState.DISCONNECTED, false);
            }
            recordConnectionTransition(ExchangeChannelConnectionState.DISCONNECTED, "Graceful WebSocket shutdown");
            shutdownExecutors();
        }
    }

    /**
     * Triggers an immediate deterministic watchdog + staleness sweep (invoked periodically in
     * runtime and directly in tests).
     */
    public void evaluateWatchdogsNow() {
        Instant now = clock.instant();
        long watchdogTimeoutSec = Math.max(5L, properties.getDeltaIndia().getWsWatchdogTimeoutSeconds());

        if (running.get() && properties.getDeltaIndia().isEnabled()) {
            WebSocketSessionHandle current = sessionRef.get();
            Instant lastFrame = lastInboundFrameUtc.get();
            if (current != null && current.isOpen() && lastFrame != null) {
                long silentSeconds = Duration.between(lastFrame, now).getSeconds();
                if (silentSeconds > watchdogTimeoutSec) {
                    String reason = "WebSocket heartbeat watchdog timeout after " + silentSeconds + "s";
                    log.warn("{}", reason);
                    lastErrorDetail.set(reason);
                    overallFeedState.set(MarketDataFeedState.RECONNECTING);
                    subscriptionConfirmed.set(false);
                    for (String sym : MarketDataInstrumentCatalog.approvedCanonicalSymbols()) {
                        snapshotCache.updateFeedState(sym, MarketDataFeedState.RECONNECTING, false);
                    }
                    recordConnectionTransition(ExchangeChannelConnectionState.DEGRADED, reason);
                    recordServiceHealth(ServiceHealthStatus.DEGRADED, reason);
                    closeCurrentSession("heartbeat watchdog timeout");
                    connectionInFlightOrOpen.set(false);
                    scheduleReconnect();
                }
            }
        }

        long staleThresholdSec = Math.max(1L, properties.getDeltaIndia().getTickerStaleThresholdSeconds());
        for (String symbol : MarketDataInstrumentCatalog.approvedCanonicalSymbols()) {
            MarketDataFeedState previousState = snapshotCache.getFeedState(symbol);
            snapshotCache.getTickerSnapshot(symbol).ifPresent(entry -> {
                long ageSec = Duration.between(entry.snapshot().exchangeTimestampUtc(), now).getSeconds();
                if (ageSec > staleThresholdSec && previousState != MarketDataFeedState.STALE) {
                    snapshotCache.updateFeedState(symbol, MarketDataFeedState.STALE, true);
                    persistInstrumentStreamState(symbol, entry.snapshot(), MarketDataStreamStatus.STALE,
                        "Ticker snapshot exceeded " + staleThresholdSec + "s freshness threshold");
                    recordServiceHealth(ServiceHealthStatus.DEGRADED,
                        "Ticker snapshot marked STALE for " + symbol + " (" + ageSec + "s old)");
                }
            });
        }
    }

    /**
     * Enqueues a raw text payload onto the bounded worker queue; drops oldest entry if full.
     */
    public void enqueueInboundPayload(String payload) {
        Instant now = clock.instant();
        lastInboundFrameUtc.set(now);
        QueuedPayload item = new QueuedPayload(payload, now);
        if (!inboundQueue.offer(item)) {
            inboundQueue.poll();
            inboundQueue.offer(item);
            droppedBurstMessages.incrementAndGet();
        }
    }

    /**
     * Synchronously parses and applies one inbound message (used both by the worker loop and by
     * deterministic unit/WS tests).
     */
    public void processInboundPayload(String rawPayload, Instant receivedAtUtc) {
        lastInboundFrameUtc.set(receivedAtUtc);
        final DeltaWsFrame frame;
        try {
            frame = normalizer.parse(rawPayload, receivedAtUtc);
        } catch (MarketDataUnavailableException ex) {
            malformedMessages.incrementAndGet();
            lastErrorDetail.set(ex.getMessage());
            log.warn("Rejected invalid Delta WS frame: {}", ex.getMessage());
            return;
        }

        switch (frame) {
            case DeltaWsFrame.HeartbeatFrame hb -> {
                lastServerHeartbeatUtc.set(hb.receivedAtUtc());
                if (overallFeedState.get() == MarketDataFeedState.STALE
                    || overallFeedState.get() == MarketDataFeedState.RECONNECTING) {
                    overallFeedState.set(MarketDataFeedState.CONNECTED);
                }
            }
            case DeltaWsFrame.SubscriptionsAckFrame ack -> {
                if (ack.success()) {
                    subscriptionConfirmed.set(true);
                    reconnectAttempt.set(0);
                    consecutiveDisconnects.set(0);
                    if (!maintenanceActive.get()) {
                        overallFeedState.set(MarketDataFeedState.CONNECTED);
                        for (String sym : MarketDataInstrumentCatalog.approvedCanonicalSymbols()) {
                            snapshotCache.updateFeedState(sym, MarketDataFeedState.CONNECTED, false);
                        }
                        recordConnectionTransition(
                            ExchangeChannelConnectionState.CONNECTED,
                            "Delta public WebSocket subscribed to v2/ticker, candlesticks, and system_status"
                        );
                        recordServiceHealth(ServiceHealthStatus.UP, "Delta public WebSocket connected");
                    }
                } else {
                    String err = ack.errorMessage() != null ? ack.errorMessage() : "Subscription error";
                    lastErrorDetail.set(err);
                    boolean rateLimited = err.toLowerCase(Locale.ROOT).contains("rate")
                        || err.toLowerCase(Locale.ROOT).contains("limit");
                    MarketDataFeedState targetState = rateLimited
                        ? MarketDataFeedState.UNAVAILABLE
                        : MarketDataFeedState.DEGRADED;
                    overallFeedState.set(targetState);
                    for (String sym : MarketDataInstrumentCatalog.approvedCanonicalSymbols()) {
                        snapshotCache.updateFeedState(sym, targetState, false);
                    }
                    recordConnectionTransition(
                        rateLimited ? ExchangeChannelConnectionState.RATE_LIMITED : ExchangeChannelConnectionState.DEGRADED,
                        err
                    );
                    recordServiceHealth(ServiceHealthStatus.DEGRADED, err);
                }
            }
            case DeltaWsFrame.SystemStatusFrame sys -> handleSystemStatus(sys);
            case DeltaWsFrame.TickerFrame ticker -> handleTickerFrame(ticker.snapshot(), receivedAtUtc);
            case DeltaWsFrame.CandleFrame candle -> snapshotCache.putCandleUpdate(
                candle.bar(), candle.closed(), "EXCHANGE_WS"
            );
            case DeltaWsFrame.BoundedMarketEventFrame ignoredEvent -> {
                // Validated bounded frame; no high-frequency persistence required in Phase 16.4.3.3
            }
            case DeltaWsFrame.IgnoredFrame ignored -> {
                // Unsupported symbol or informational frame ignored safely
            }
        }
    }

    public WebSocketEngineStatusSnapshot getStatusSnapshot() {
        return new WebSocketEngineStatusSnapshot(
            properties.getDeltaIndia().isEnabled() && properties.getDeltaIndia().isWsEnabled(),
            running.get(),
            overallFeedState.get(),
            subscriptionConfirmed.get(),
            maintenanceActive.get(),
            lastInboundFrameUtc.get(),
            lastServerHeartbeatUtc.get(),
            lastSuccessfulUpdateUtc.get(),
            reconnectAttempt.get(),
            consecutiveDisconnects.get(),
            droppedBurstMessages.get(),
            malformedMessages.get(),
            lastErrorDetail.get()
        );
    }

    /**
     * Exposed for deterministic tests verifying backoff + jitter + cooldown ceiling.
     */
    public long computeReconnectDelayMillis(int attempt, int disconnectStreak) {
        long initialMs = Math.max(100L, properties.getDeltaIndia().getWsReconnectInitialDelay().toMillis());
        long maxMs = Math.max(initialMs, properties.getDeltaIndia().getWsReconnectMaxDelay().toMillis());
        long exponential = initialMs * (1L << Math.min(Math.max(0, attempt), 10));
        long capped = Math.min(maxMs, exponential);
        if (disconnectStreak >= properties.getDeltaIndia().getWsConsecutiveDisconnectThreshold()) {
            capped = Math.max(capped, properties.getDeltaIndia().getWsCircuitCooldown().toMillis());
        }
        double jitter = jitterSupplier.getAsDouble();
        return Math.max(50L, Math.round(capped * jitter));
    }

    void connectSynchronized(boolean isReconnect) {
        synchronized (lifecycleLock) {
            if (!running.get() || !properties.getDeltaIndia().isEnabled() || !properties.getDeltaIndia().isWsEnabled()) {
                return;
            }
            if (!connectionInFlightOrOpen.compareAndSet(false, true)) {
                return;
            }

            URI wsUri = validatedWsUri();
            if (wsUri == null) {
                connectionInFlightOrOpen.set(false);
                overallFeedState.set(MarketDataFeedState.UNAVAILABLE);
                lastErrorDetail.set("Invalid Delta public WebSocket URL configured");
                return;
            }

            overallFeedState.set(isReconnect ? MarketDataFeedState.RECONNECTING : MarketDataFeedState.DEGRADED);
            subscriptionConfirmed.set(false);
            recordConnectionTransition(
                ExchangeChannelConnectionState.CONNECTING,
                isReconnect ? "Reconnecting Delta public WebSocket" : "Connecting Delta public WebSocket"
            );

            try {
                WebSocketSessionHandle handle = transport.connect(
                    wsUri,
                    properties.getDeltaIndia().getWsConnectTimeout(),
                    new DeltaWsTransportListener() {
                        @Override
                        public void onTextMessage(String payload) {
                            enqueueInboundPayload(payload);
                        }

                        @Override
                        public void onClosed(int statusCode, String reason) {
                            handleDisconnect("WebSocket closed (" + statusCode + "): " + reason);
                        }

                        @Override
                        public void onError(Throwable error) {
                            handleDisconnect("WebSocket transport error: "
                                + (error != null ? error.getClass().getSimpleName() : "unknown"));
                        }
                    }
                );
                sessionRef.set(handle);
                lastInboundFrameUtc.set(clock.instant());

                boolean hbSent = handle.sendText("{\"type\":\"enable_heartbeat\"}");
                boolean subSent = handle.sendText(buildSubscribeJson());
                if (!hbSent || !subSent) {
                    throw new IllegalStateException("Failed to send heartbeat/subscribe frames on WebSocket open");
                }

                if (isReconnect) {
                    reconcileTickersViaRest();
                }

                overallFeedState.set(MarketDataFeedState.CONNECTED);
                reconnectAttempt.set(0);
                consecutiveDisconnects.set(0);
                lastErrorDetail.set(null);
            } catch (Exception ex) {
                connectionInFlightOrOpen.set(false);
                closeCurrentSession("connect failure");
                handleDisconnect("WebSocket connect failed: " + ex.getMessage());
            }
        }
    }

    private void handleTickerFrame(DeltaTickerSnapshot snapshot, Instant receivedAtUtc) {
        snapshotCache.putTickerSnapshot(snapshot, MarketDataFeedState.CONNECTED, "EXCHANGE_WS");
        lastSuccessfulUpdateUtc.set(receivedAtUtc);
        if (!maintenanceActive.get() && overallFeedState.get() != MarketDataFeedState.CONNECTED) {
            overallFeedState.set(MarketDataFeedState.CONNECTED);
        }

        Instant lastPersist = lastDbTickPersistAt.get(snapshot.canonicalSymbol());
        if (lastPersist == null || Duration.between(lastPersist, receivedAtUtc).getSeconds() >= DB_TICKER_THROTTLE_SECONDS) {
            lastDbTickPersistAt.put(snapshot.canonicalSymbol(), receivedAtUtc);
            persistInstrumentStreamState(snapshot.canonicalSymbol(), snapshot, MarketDataStreamStatus.CONNECTED, null);
        }
    }

    private void handleSystemStatus(DeltaWsFrame.SystemStatusFrame sys) {
        String eventLower = sys.event().toLowerCase(Locale.ROOT);
        if (eventLower.contains("maintenance") && (eventLower.contains("start") || eventLower.contains("active"))) {
            maintenanceActive.set(true);
            overallFeedState.set(MarketDataFeedState.UNAVAILABLE);
            lastErrorDetail.set("Exchange maintenance active: " + sys.detail());
            for (String sym : MarketDataInstrumentCatalog.approvedCanonicalSymbols()) {
                snapshotCache.updateFeedState(sym, MarketDataFeedState.UNAVAILABLE, true);
            }
            recordConnectionTransition(ExchangeChannelConnectionState.DEGRADED, "Exchange maintenance started");
            recordServiceHealth(ServiceHealthStatus.DEGRADED, "Delta India maintenance started");
        } else if (eventLower.contains("finish") || eventLower.contains("operational") || eventLower.contains("end")) {
            maintenanceActive.set(false);
            lastErrorDetail.set(null);
            overallFeedState.set(MarketDataFeedState.CONNECTED);
            for (String sym : MarketDataInstrumentCatalog.approvedCanonicalSymbols()) {
                snapshotCache.updateFeedState(sym, MarketDataFeedState.CONNECTED, false);
            }
            reconcileTickersViaRest();
            recordConnectionTransition(ExchangeChannelConnectionState.CONNECTED, "Exchange maintenance finished");
            recordServiceHealth(ServiceHealthStatus.UP, "Delta India maintenance finished");
        }
    }

    void handleDisconnect(String reason) {
        sessionRef.set(null);
        connectionInFlightOrOpen.set(false);
        subscriptionConfirmed.set(false);
        if (!running.get()) {
            overallFeedState.set(MarketDataFeedState.DISCONNECTED);
            return;
        }
        int disconnects = consecutiveDisconnects.incrementAndGet();
        lastErrorDetail.set(reason);
        MarketDataFeedState nextState = disconnects >= properties.getDeltaIndia().getWsConsecutiveDisconnectThreshold()
            ? MarketDataFeedState.DEGRADED
            : MarketDataFeedState.RECONNECTING;
        overallFeedState.set(nextState);
        for (String sym : MarketDataInstrumentCatalog.approvedCanonicalSymbols()) {
            snapshotCache.updateFeedState(sym, nextState, false);
        }
        recordConnectionTransition(ExchangeChannelConnectionState.DEGRADED, reason);
        recordServiceHealth(ServiceHealthStatus.DEGRADED, reason);
        scheduleReconnect();
    }

    private void scheduleReconnect() {
        if (!running.get() || scheduler == null || scheduler.isShutdown()) {
            return;
        }
        ScheduledFuture<?> existing = pendingReconnectTask;
        if (existing != null && !existing.isDone()) {
            return;
        }
        int attempt = reconnectAttempt.getAndIncrement();
        long delayMs = computeReconnectDelayMillis(attempt, consecutiveDisconnects.get());
        pendingReconnectTask = scheduler.schedule(() -> connectSynchronized(true), delayMs, TimeUnit.MILLISECONDS);
    }

    private void reconcileTickersViaRest() {
        if (restClient == null || !properties.getDeltaIndia().isEnabled()) {
            return;
        }
        for (String sym : MarketDataInstrumentCatalog.approvedCanonicalSymbols()) {
            try {
                DeltaTickerSnapshot ticker = restClient.fetchTicker(sym);
                snapshotCache.putTickerSnapshot(ticker, MarketDataFeedState.CONNECTED, "EXCHANGE_REST_RECONCILED");
                lastSuccessfulUpdateUtc.set(clock.instant());
            } catch (RuntimeException ex) {
                log.debug("REST ticker reconciliation skipped/failed for {}: {}", sym, ex.getMessage());
            }
        }
    }

    private String buildSubscribeJson() throws Exception {
        var cfg = properties.getDeltaIndia();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("channels", DeltaPublicChannelCatalog.buildSubscriptionChannels(
            cfg.getWsCandleResolutions(),
            cfg.isWsSubscribeSystemStatus(),
            cfg.isWsSubscribeAllTrades()
        ));
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("type", "subscribe");
        root.put("payload", payload);
        return objectMapper.writeValueAsString(root);
    }

    private URI validatedWsUri() {
        String raw = properties.getDeltaIndia().getWsBaseUrl();
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            URI uri = URI.create(raw.trim());
            String scheme = uri.getScheme();
            String host = uri.getHost();
            boolean loopback = "localhost".equalsIgnoreCase(host) || "127.0.0.1".equals(host);
            if ("wss".equalsIgnoreCase(scheme) || ("ws".equalsIgnoreCase(scheme) && loopback)) {
                return uri;
            }
            return null;
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private void ensureExecutorsStarted() {
        if (scheduler == null || scheduler.isShutdown()) {
            scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "md-ws-watchdog");
                t.setDaemon(true);
                return t;
            });
        }
        if (workerExecutor == null || workerExecutor.isShutdown()) {
            workerExecutor = Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "md-ws-worker");
                t.setDaemon(true);
                return t;
            });
            workerExecutor.submit(this::runInboundWorkerLoop);
        }
    }

    private void runInboundWorkerLoop() {
        while (running.get() && !Thread.currentThread().isInterrupted()) {
            try {
                QueuedPayload payload = inboundQueue.poll(500, TimeUnit.MILLISECONDS);
                if (payload != null) {
                    processInboundPayload(payload.rawJson(), payload.receivedAtUtc());
                }
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                break;
            } catch (RuntimeException ex) {
                log.warn("Unexpected error processing WS market-data payload: {}", ex.getMessage());
            }
        }
    }

    private void startWatchdogLoop() {
        ScheduledFuture<?> current = watchdogTask;
        if (current == null || current.isDone()) {
            watchdogTask = scheduler.scheduleAtFixedRate(
                this::evaluateWatchdogsNow,
                WATCHDOG_POLL_SECONDS,
                WATCHDOG_POLL_SECONDS,
                TimeUnit.SECONDS
            );
        }
    }

    private void cancelScheduledTasks() {
        if (watchdogTask != null) {
            watchdogTask.cancel(true);
            watchdogTask = null;
        }
        if (pendingReconnectTask != null) {
            pendingReconnectTask.cancel(true);
            pendingReconnectTask = null;
        }
    }

    private void closeCurrentSession(String reason) {
        WebSocketSessionHandle handle = sessionRef.getAndSet(null);
        if (handle != null) {
            handle.closeNormal(reason);
        }
    }

    private void shutdownExecutors() {
        if (workerExecutor != null) {
            workerExecutor.shutdownNow();
            workerExecutor = null;
        }
        if (scheduler != null) {
            scheduler.shutdownNow();
            scheduler = null;
        }
        inboundQueue.clear();
    }

    private void persistInstrumentStreamState(
        String symbol,
        DeltaTickerSnapshot snapshot,
        MarketDataStreamStatus status,
        String errorDetail
    ) {
        if (transactionTemplate == null || exchangeRepository == null || instrumentRepository == null || streamStateRepository == null) {
            return;
        }
        try {
            transactionTemplate.executeWithoutResult(tx -> {
                ExchangeEntity exchange = exchangeRepository.findByExchangeCode(
                    MarketDataInstrumentCatalog.EXCHANGE_CODE_DELTA_INDIA
                ).orElse(null);
                InstrumentEntity instrument = instrumentRepository.findBySymbol(symbol).orElse(null);
                if (exchange == null || instrument == null) {
                    return;
                }
                MarketDataStreamStateEntity state = streamStateRepository
                    .findByExchange_IdAndInstrument_IdAndChannelTypeAndTimeframeCode(
                        exchange.getId(),
                        instrument.getId(),
                        MarketDataChannelType.WEBSOCKET_PUBLIC,
                        MarketDataInstrumentCatalog.CHANNEL_SCOPE_ALL
                    )
                    .orElseGet(() -> {
                        MarketDataStreamStateEntity created = new MarketDataStreamStateEntity();
                        created.setExchange(exchange);
                        created.setInstrument(instrument);
                        created.setChannelType(MarketDataChannelType.WEBSOCKET_PUBLIC);
                        created.setTimeframeCode(MarketDataInstrumentCatalog.CHANNEL_SCOPE_ALL);
                        return created;
                    });
                state.setStreamStatus(status);
                if (snapshot != null) {
                    state.setLastExchangeEventUtc(snapshot.exchangeTimestampUtc());
                    state.setLastIngestedUtc(snapshot.ingestedAtUtc());
                    state.setLatestPrice(snapshot.lastPrice());
                    state.setLatestMarkPrice(snapshot.markPrice());
                    state.setChange24hPct(snapshot.change24hPct());
                }
                state.setConsecutiveFailures(status == MarketDataStreamStatus.CONNECTED ? 0 : consecutiveDisconnects.get());
                state.setLastErrorDetail(truncate(errorDetail));
                streamStateRepository.save(state);
            });
        } catch (RuntimeException ex) {
            log.warn("Failed to persist WS stream state for {}: {}", symbol, ex.getMessage());
        }
    }

    private void recordConnectionTransition(ExchangeChannelConnectionState nextState, String detail) {
        ExchangeChannelConnectionState prev = lastRecordedConnEvent.getAndSet(nextState);
        if (prev == nextState || transactionTemplate == null || exchangeRepository == null || connectionEventRepository == null) {
            return;
        }
        try {
            transactionTemplate.executeWithoutResult(tx -> {
                ExchangeEntity exchange = exchangeRepository.findByExchangeCode(
                    MarketDataInstrumentCatalog.EXCHANGE_CODE_DELTA_INDIA
                ).orElse(null);
                if (exchange == null) {
                    return;
                }
                ExchangeConnectionEventEntity evt = new ExchangeConnectionEventEntity();
                evt.setExchange(exchange);
                evt.setChannelType(ExchangeChannelType.WEBSOCKET_PUBLIC);
                evt.setConnectionState(nextState);
                evt.setReasonDetail(truncate(detail != null ? detail : nextState.name()));
                evt.setOccurredAtUtc(clock.instant());
                connectionEventRepository.save(evt);
            });
        } catch (RuntimeException ex) {
            log.warn("Failed to persist WS connection transition event: {}", ex.getMessage());
        }
    }

    private void recordServiceHealth(ServiceHealthStatus healthStatus, String message) {
        if (transactionTemplate == null || serviceHealthEventRepository == null) {
            return;
        }
        try {
            transactionTemplate.executeWithoutResult(tx -> {
                ServiceHealthEventEntity evt = new ServiceHealthEventEntity();
                evt.setComponentName(COMPONENT_WS);
                evt.setHealthStatus(healthStatus);
                evt.setErrorMessage(truncate(message));
                evt.setCheckedAtUtc(clock.instant());
                serviceHealthEventRepository.save(evt);
            });
        } catch (RuntimeException ex) {
            log.warn("Failed to persist WS health event: {}", ex.getMessage());
        }
    }

    private static String truncate(String detail) {
        if (detail == null || detail.isBlank()) {
            return null;
        }
        String trimmed = detail.trim();
        return trimmed.length() <= 255 ? trimmed : trimmed.substring(0, 255);
    }
}
