package com.algoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.exception.MarketDataUnavailableException;
import com.algoforge.config.MarketDataProperties;
import com.algoforge.entity.ServiceHealthEventEntity;
import com.algoforge.enums.MarketDataFeedState;
import com.algoforge.enums.ServiceHealthStatus;
import com.algoforge.enums.StrategyTimeframe;
import com.algoforge.repository.ServiceHealthEventRepository;
import com.algoforge.service.marketdata.cache.MarketDataSnapshotCache.CacheWriteResult;
import com.algoforge.service.marketdata.cache.MarketDataSnapshotCache.CachedTickerEntry;
import com.algoforge.service.marketdata.cache.RedisRespTransport;
import com.algoforge.service.marketdata.cache.ResilientMarketDataSnapshotStore;
import com.algoforge.service.marketdata.cache.TcpRespRedisTransport;
import com.algoforge.service.marketdata.delta.DeltaIndiaApiDtos.DeltaCandleBar;
import com.algoforge.service.marketdata.delta.DeltaIndiaApiDtos.DeltaTickerSnapshot;
import com.algoforge.service.marketdata.delta.DeltaIndiaPublicRestClient;
import com.algoforge.service.marketdata.ws.DeltaPublicChannelCatalog;
import com.algoforge.service.marketdata.ws.DeltaPublicWebSocketLifecycleManager;
import com.algoforge.service.marketdata.ws.DeltaPublicWebSocketTransport;
import com.algoforge.service.marketdata.ws.DeltaWsPayloadNormalizer;
import com.algoforge.service.marketdata.ws.DeltaWsPayloadNormalizer.DeltaWsFrame;
import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

/**
 * Deterministic unit tests for Phase 16.4.3.3:
 * - Official Delta public WS channel enforcement & legacy/private rejection
 * - Ticker & candlestick WS payload normalization, BigDecimal & microsecond/second timestamp units
 * - Duplicate/out-of-order rejection, unfinished vs closed candle handling, stale-data transitions
 * - WebSocket lifecycle manager (connect, subscribe, heartbeat, 35s watchdog, backoff+reconnect, shutdown)
 * - Redis RESP2 snapshot cache serialization, TTL expiry, atomic replacement & degraded fallback
 */
class MarketDataWsAndRedisUnitTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    static final class MutableClock extends Clock {
        private Instant current;

        MutableClock(Instant initial) {
            this.current = initial;
        }

        void advanceSeconds(long seconds) {
            this.current = this.current.plusSeconds(seconds);
        }

        @Override
        public java.time.ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return current;
        }
    }

    @Test
    void channelCatalogAllowsOfficialPublicChannelsAndRejectsLegacyOrPrivateChannels() {
        DeltaPublicChannelCatalog.validatePublicChannelName("v2/ticker");
        DeltaPublicChannelCatalog.validatePublicChannelName("candlestick_1m");
        DeltaPublicChannelCatalog.validatePublicChannelName("candlestick_1d");
        DeltaPublicChannelCatalog.validatePublicChannelName("system_status");
        DeltaPublicChannelCatalog.validatePublicChannelName("all_trades");
        DeltaPublicChannelCatalog.validatePublicChannelName("ob_l1");
        DeltaPublicChannelCatalog.validatePublicChannelName("ob_l2");
        DeltaPublicChannelCatalog.validatePublicChannelName("ob_updates");

        assertEquals(
            "LEGACY_WS_CHANNEL_REJECTED",
            assertThrows(BusinessRuleViolationException.class,
                () -> DeltaPublicChannelCatalog.validatePublicChannelName("l1_orderbook")).getErrorCode()
        );
        assertEquals(
            "LEGACY_WS_CHANNEL_REJECTED",
            assertThrows(BusinessRuleViolationException.class,
                () -> DeltaPublicChannelCatalog.validatePublicChannelName("l2_orderbook")).getErrorCode()
        );
        assertEquals(
            "LEGACY_WS_CHANNEL_REJECTED",
            assertThrows(BusinessRuleViolationException.class,
                () -> DeltaPublicChannelCatalog.validatePublicChannelName("l2_updates")).getErrorCode()
        );
        assertEquals(
            "PRIVATE_WS_CHANNEL_FORBIDDEN",
            assertThrows(BusinessRuleViolationException.class,
                () -> DeltaPublicChannelCatalog.validatePublicChannelName("orders")).getErrorCode()
        );
    }

    @Test
    void normalizerParsesTickerMicrosecondsAndCandleSecondsSeparatingUnfinishedFromClosed() {
        DeltaWsPayloadNormalizer normalizer = new DeltaWsPayloadNormalizer(objectMapper);
        Instant received = Instant.parse("2026-12-06T10:00:00Z");

        String tickerJson = """
            {
              "type": "v2/ticker",
              "symbol": "BTCUSD",
              "time": "2020-01-01T00:00:00Z",
              "timestamp": 1765015200123456,
              "close": 94500.5,
              "mark_price": "94499.25",
              "spot_price": "94490.00",
              "mark_change_24h": "-1.25",
              "quotes": {"best_bid": "94500.0", "best_ask": "94500.5"}
            }
            """;
        DeltaWsFrame tickerFrame = normalizer.parse(tickerJson, received);
        assertTrue(tickerFrame instanceof DeltaWsFrame.TickerFrame);
        DeltaTickerSnapshot snap = ((DeltaWsFrame.TickerFrame) tickerFrame).snapshot();
        assertEquals("BTC", snap.canonicalSymbol());
        assertEquals(Instant.ofEpochSecond(1765015200L, 123_456_000L), snap.exchangeTimestampUtc());
        assertEquals(0, new BigDecimal("94500.5").compareTo(snap.lastPrice()));
        assertEquals(0, new BigDecimal("94499.25").compareTo(snap.markPrice()));

        // Out-of-unit seconds ticker rejected cleanly
        String badTicker = """
            {"type":"v2/ticker","symbol":"BTCUSD","timestamp":1765015200,"close":94500,"mark_price":94499}
            """;
        assertEquals("MARKET_DATA_INVALID_TIMESTAMP",
            assertThrows(MarketDataUnavailableException.class, () -> normalizer.parse(badTicker, received)).getErrorCode());

        // Candlestick seconds + unfinished vs closed flag
        String openCandleJson = """
            {"type":"candlestick_1m","symbol":"ETHUSD","time":1765015140,"open":3400,"high":3410,"low":3395,"close":"3405.5","volume":120,"is_closed":false}
            """;
        DeltaWsFrame openCandleFrame = normalizer.parse(openCandleJson, received);
        assertTrue(openCandleFrame instanceof DeltaWsFrame.CandleFrame cf && !cf.closed()
            && cf.bar().openTimeUtc().equals(Instant.ofEpochSecond(1765015140L))
            && cf.bar().closeTimeUtc().equals(Instant.ofEpochSecond(1765015200L)));

        String closedCandleJson = """
            {"type":"candlestick_1m","symbol":"ETHUSD","time":1765015140,"open":3400,"high":3415,"low":3395,"close":"3412.0","volume":250,"is_closed":true}
            """;
        DeltaWsFrame closedCandleFrame = normalizer.parse(closedCandleJson, received);
        assertTrue(closedCandleFrame instanceof DeltaWsFrame.CandleFrame cf && cf.closed());

        // OHLC invariant violation rejected
        String invalidOhlc = """
            {"type":"candlestick_1m","symbol":"ETHUSD","time":1765015140,"open":3400,"high":3390,"low":3395,"close":3405,"volume":10}
            """;
        assertEquals("MARKET_DATA_INVALID_PAYLOAD",
            assertThrows(MarketDataUnavailableException.class, () -> normalizer.parse(invalidOhlc, received)).getErrorCode());
    }

    @Test
    void cacheHandlesMonotonicDuplicateOutOfOrderStaleAndClosedCandleProtection() {
        MarketDataProperties props = buildProps(false, false);
        MutableClock clock = new MutableClock(Instant.parse("2026-12-06T10:00:00Z"));
        RedisRespTransport transport = mock(RedisRespTransport.class);
        ServiceHealthEventRepository healthRepo = mock(ServiceHealthEventRepository.class);
        ResilientMarketDataSnapshotStore store = new ResilientMarketDataSnapshotStore(
            props, transport, objectMapper, healthRepo, clock
        );

        DeltaTickerSnapshot t1 = sampleTicker("BTC", "BTCUSD", "94000.00", Instant.parse("2026-12-06T09:59:50Z"), clock.instant());
        DeltaTickerSnapshot tOld = sampleTicker("BTC", "BTCUSD", "93900.00", Instant.parse("2026-12-06T09:59:40Z"), clock.instant());
        DeltaTickerSnapshot tNew = sampleTicker("BTC", "BTCUSD", "94150.00", Instant.parse("2026-12-06T09:59:55Z"), clock.instant());

        assertEquals(CacheWriteResult.UPDATED, store.putTickerSnapshot(t1, MarketDataFeedState.CONNECTED, "EXCHANGE_WS"));
        assertEquals(CacheWriteResult.SKIPPED_DUPLICATE, store.putTickerSnapshot(t1, MarketDataFeedState.CONNECTED, "EXCHANGE_WS"));
        assertEquals(CacheWriteResult.SKIPPED_OUT_OF_ORDER, store.putTickerSnapshot(tOld, MarketDataFeedState.CONNECTED, "EXCHANGE_WS"));
        assertEquals(CacheWriteResult.UPDATED, store.putTickerSnapshot(tNew, MarketDataFeedState.CONNECTED, "EXCHANGE_WS"));

        // Closed candle cannot be overwritten by an unclosed intrabar update at the same timestamp
        DeltaCandleBar barClosed = new DeltaCandleBar(
            "ETH", "ETHUSD", StrategyTimeframe.M1,
            Instant.ofEpochSecond(1765015140L), Instant.ofEpochSecond(1765015200L),
            new BigDecimal("3400"), new BigDecimal("3415"), new BigDecimal("3395"), new BigDecimal("3412"), new BigDecimal("200")
        );
        DeltaCandleBar barOpen = new DeltaCandleBar(
            "ETH", "ETHUSD", StrategyTimeframe.M1,
            Instant.ofEpochSecond(1765015140L), Instant.ofEpochSecond(1765015200L),
            new BigDecimal("3400"), new BigDecimal("3410"), new BigDecimal("3395"), new BigDecimal("3405"), new BigDecimal("120")
        );
        assertEquals(CacheWriteResult.UPDATED, store.putCandleUpdate(barClosed, true, "EXCHANGE_WS"));
        assertEquals(CacheWriteResult.SKIPPED_OUT_OF_ORDER, store.putCandleUpdate(barOpen, false, "EXCHANGE_WS"));
        assertEquals(CacheWriteResult.SKIPPED_DUPLICATE, store.putCandleUpdate(barClosed, true, "EXCHANGE_WS"));

        // Stale transition preserves original price & timestamp after > 60s
        clock.advanceSeconds(70);
        Optional<CachedTickerEntry> staleRead = store.getTickerSnapshot("BTC");
        assertTrue(staleRead.isPresent());
        assertTrue(staleRead.get().stale());
        assertEquals(MarketDataFeedState.STALE, staleRead.get().feedState());
        assertEquals(0, new BigDecimal("94150.00").compareTo(staleRead.get().snapshot().lastPrice()));
        assertEquals(Instant.parse("2026-12-06T09:59:55Z"), staleRead.get().snapshot().exchangeTimestampUtc());
    }

    @Test
    void redisCacheSupportsRespWireSerializationTtlAtomicReplacementAndDegradedFallback() throws Exception {
        MarketDataProperties props = buildProps(true, true);
        props.getRedis().setTickerTtlSeconds(2);
        MutableClock clock = new MutableClock(Instant.parse("2026-12-06T10:00:00Z"));
        ServiceHealthEventRepository healthRepo = mock(ServiceHealthEventRepository.class);

        try (MiniRespRedisServer miniRedis = new MiniRespRedisServer()) {
            props.getRedis().setHost("127.0.0.1");
            props.getRedis().setPort(miniRedis.port());
            TcpRespRedisTransport tcpTransport = new TcpRespRedisTransport(props);
            assertTrue(tcpTransport.ping());

            ResilientMarketDataSnapshotStore store = new ResilientMarketDataSnapshotStore(
                props, tcpTransport, objectMapper, healthRepo, clock
            );

            DeltaTickerSnapshot first = sampleTicker("BTC", "BTCUSD", "94000.00", clock.instant(), clock.instant());
            DeltaTickerSnapshot second = sampleTicker("BTC", "BTCUSD", "94250.00", clock.instant().plusSeconds(1), clock.instant().plusSeconds(1));
            store.putTickerSnapshot(first, MarketDataFeedState.CONNECTED, "EXCHANGE_WS");
            store.putTickerSnapshot(second, MarketDataFeedState.CONNECTED, "EXCHANGE_WS");

            assertTrue(store.getCacheHealth().redisHealthy());
            assertEquals("REDIS", store.getCacheHealth().cacheMode());

            Optional<CachedTickerEntry> fromRedis = store.getRedisOnlyTickerSnapshot("BTC");
            assertTrue(fromRedis.isPresent());
            assertEquals(0, new BigDecimal("94250.00").compareTo(fromRedis.get().snapshot().lastPrice()));
            assertEquals(2L, tcpTransport.ttlSeconds("algoforge:md:ticker:DELTA_INDIA:BTC"));

            // Simulate TTL expiry in Redis
            miniRedis.expireAllNow();
            assertTrue(store.getRedisOnlyTickerSnapshot("BTC").isEmpty());

            // Simulate Redis server shutdown -> degraded fallback preserves engine availability
            miniRedis.close();
            DeltaTickerSnapshot third = sampleTicker("BTC", "BTCUSD", "94300.00", clock.instant().plusSeconds(5), clock.instant().plusSeconds(5));
            assertEquals(CacheWriteResult.UPDATED, store.putTickerSnapshot(third, MarketDataFeedState.CONNECTED, "EXCHANGE_WS"));
            assertFalse(store.getCacheHealth().redisHealthy());
            assertEquals("DEGRADED_IN_MEMORY", store.getCacheHealth().cacheMode());
            Optional<CachedTickerEntry> fallbackRead = store.getTickerSnapshot("BTC");
            assertTrue(fallbackRead.isPresent());
            assertEquals(0, new BigDecimal("94300.00").compareTo(fallbackRead.get().snapshot().lastPrice()));
            verify(healthRepo, atLeastOnce()).save(any(ServiceHealthEventEntity.class));
        }
    }

    @Test
    void webSocketLifecycleCoversConnectSubscribeHeartbeatWatchdogReconnectRestoreAndGracefulShutdown() throws Exception {
        MarketDataProperties props = buildProps(true, false);
        props.getDeltaIndia().setWsEnabled(true);
        props.getDeltaIndia().setWsWatchdogTimeoutSeconds(35);
        props.getDeltaIndia().setTickerStaleThresholdSeconds(60);
        props.getDeltaIndia().setWsReconnectInitialDelay(Duration.ofMillis(100));
        props.getDeltaIndia().setWsReconnectMaxDelay(Duration.ofMillis(800));
        props.getDeltaIndia().setWsConsecutiveDisconnectThreshold(3);
        props.getDeltaIndia().setWsCircuitCooldown(Duration.ofMillis(1500));

        MutableClock clock = new MutableClock(Instant.parse("2026-12-06T10:00:00Z"));
        RedisRespTransport redisTransport = mock(RedisRespTransport.class);
        ServiceHealthEventRepository healthRepo = mock(ServiceHealthEventRepository.class);
        ResilientMarketDataSnapshotStore store = new ResilientMarketDataSnapshotStore(
            props, redisTransport, objectMapper, healthRepo, clock
        );

        DeltaIndiaPublicRestClient restClient = mock(DeltaIndiaPublicRestClient.class);
        when(restClient.fetchTicker("BTC")).thenReturn(
            sampleTicker("BTC", "BTCUSD", "94500.00", clock.instant().plusSeconds(50), clock.instant().plusSeconds(50))
        );
        when(restClient.fetchTicker("ETH")).thenReturn(
            sampleTicker("ETH", "ETHUSD", "3450.00", clock.instant().plusSeconds(50), clock.instant().plusSeconds(50))
        );
        when(restClient.fetchTicker("PAXG")).thenReturn(
            sampleTicker("PAXG", "PAXGUSD", "2910.00", clock.instant().plusSeconds(50), clock.instant().plusSeconds(50))
        );

        RecordingWsTransport wsTransport = new RecordingWsTransport();
        org.springframework.transaction.support.TransactionTemplate txTemplate =
            new org.springframework.transaction.support.TransactionTemplate() {
                @Override
                public <T> T execute(org.springframework.transaction.support.TransactionCallback<T> action) {
                    return action.doInTransaction(mock(org.springframework.transaction.TransactionStatus.class));
                }
            };
        DeltaPublicWebSocketLifecycleManager manager = new DeltaPublicWebSocketLifecycleManager(
            props,
            wsTransport,
            new DeltaWsPayloadNormalizer(objectMapper),
            store,
            restClient,
            objectMapper,
            null, null, null, null,
            healthRepo,
            txTemplate,
            clock,
            () -> 1.0
        );

        // Disabled guard check
        props.getDeltaIndia().setEnabled(false);
        manager.start();
        assertFalse(manager.isRunning());
        assertEquals(0, wsTransport.connectCount.get());

        // Enabled start connects, prevents duplicate connect, sends enable_heartbeat + subscribe
        props.getDeltaIndia().setEnabled(true);
        manager.start();
        manager.start(); // duplicate start ignored
        assertTrue(manager.isRunning());
        assertEquals(1, wsTransport.connectCount.get());
        assertEquals(2, wsTransport.sentMessages.size());
        assertEquals("{\"type\":\"enable_heartbeat\"}", wsTransport.sentMessages.get(0));
        assertTrue(wsTransport.sentMessages.get(1).contains("\"v2/ticker\""));
        assertTrue(wsTransport.sentMessages.get(1).contains("\"candlestick_1m\""));
        assertTrue(wsTransport.sentMessages.get(1).contains("\"system_status\""));
        assertFalse(wsTransport.sentMessages.get(1).contains("l1_orderbook"));

        // Receive subscription ack + heartbeat + live ticker + malformed frame
        manager.processInboundPayload("{\"type\":\"subscriptions\"}", clock.instant());
        clock.advanceSeconds(10);
        manager.processInboundPayload("{\"type\":\"heartbeat\"}", clock.instant());
        long micros = clock.instant().toEpochMilli() * 1000L;
        manager.processInboundPayload("""
            {"type":"v2/ticker","symbol":"BTCUSD","timestamp":%d,"close":94250.5,"mark_price":"94249.0"}
            """.formatted(micros), clock.instant());
        clock.advanceSeconds(1);
        manager.processInboundPayload("{broken-json", clock.instant());

        assertTrue(manager.getStatusSnapshot().subscriptionConfirmed());
        assertEquals(MarketDataFeedState.CONNECTED, manager.getStatusSnapshot().overallFeedState());
        assertNotNull(manager.getStatusSnapshot().lastServerHeartbeatUtc());
        assertEquals(1L, manager.getStatusSnapshot().malformedMessages());

        // Watchdog timeout (>35s silence) closes session, sets RECONNECTING, and triggers backoff reconnect + REST reconciliation
        clock.advanceSeconds(40);
        manager.evaluateWatchdogsNow();
        assertTrue(wsTransport.lastSession().closed.get());

        // Wait briefly for scheduled 100ms reconnect to fire
        long deadline = System.currentTimeMillis() + 3000L;
        while (wsTransport.connectCount.get() < 2 && System.currentTimeMillis() < deadline) {
            Thread.sleep(25);
        }
        assertEquals(2, wsTransport.connectCount.get());
        assertTrue(wsTransport.sentMessages.size() >= 4);
        verify(restClient, times(1)).fetchTicker("BTC");

        // Stale threshold (>60s) marks cached snapshot STALE without altering price/timestamp and records health event
        clock.advanceSeconds(75);
        manager.evaluateWatchdogsNow();
        Optional<CachedTickerEntry> staleEntry = store.getTickerSnapshot("BTC");
        assertTrue(staleEntry.isPresent() && staleEntry.get().stale());
        assertEquals(MarketDataFeedState.STALE, staleEntry.get().feedState());
        verify(healthRepo, atLeastOnce()).save(any(ServiceHealthEventEntity.class));

        // Maintenance event transitions to UNAVAILABLE, maintenance_finished restores
        manager.processInboundPayload("{\"type\":\"system_status\",\"event\":\"maintenance_started\"}", clock.instant());
        assertTrue(manager.getStatusSnapshot().maintenanceActive());
        assertEquals(MarketDataFeedState.UNAVAILABLE, manager.getStatusSnapshot().overallFeedState());

        manager.processInboundPayload("{\"type\":\"system_status\",\"event\":\"maintenance_finished\"}", clock.instant().plusSeconds(5));
        assertFalse(manager.getStatusSnapshot().maintenanceActive());

        // Verify exponential backoff + cooldown math
        assertEquals(100L, manager.computeReconnectDelayMillis(0, 1));
        assertEquals(200L, manager.computeReconnectDelayMillis(1, 1));
        assertEquals(1500L, manager.computeReconnectDelayMillis(1, 3));

        // Graceful shutdown
        manager.stop();
        assertFalse(manager.isRunning());
        assertEquals(MarketDataFeedState.DISCONNECTED, manager.getStatusSnapshot().overallFeedState());
    }

    private static MarketDataProperties buildProps(boolean enabled, boolean redisEnabled) {
        MarketDataProperties props = new MarketDataProperties();
        props.getDeltaIndia().setEnabled(enabled);
        props.getDeltaIndia().setTickerStaleThresholdSeconds(60);
        props.getRedis().setEnabled(redisEnabled);
        props.getRedis().setTickerTtlSeconds(120);
        return props;
    }

    private static DeltaTickerSnapshot sampleTicker(
        String canonical,
        String exchangeSym,
        String price,
        Instant exchangeTs,
        Instant ingestedTs
    ) {
        BigDecimal p = new BigDecimal(price);
        return new DeltaTickerSnapshot(
            canonical, exchangeSym, "USD",
            p, p, p, null, null, null, null, new BigDecimal("1.50"),
            null, null, null, null,
            exchangeTs, ingestedTs
        );
    }

    private static final class RecordingWsTransport implements DeltaPublicWebSocketTransport {
        final AtomicInteger connectCount = new AtomicInteger();
        final List<String> sentMessages = new CopyOnWriteArrayList<>();
        final List<MockSession> sessions = new CopyOnWriteArrayList<>();

        @Override
        public WebSocketSessionHandle connect(URI uri, Duration connectTimeout, DeltaWsTransportListener listener) {
            connectCount.incrementAndGet();
            MockSession session = new MockSession(sentMessages);
            sessions.add(session);
            return session;
        }

        MockSession lastSession() {
            return sessions.getLast();
        }
    }

    private static final class MockSession implements DeltaPublicWebSocketTransport.WebSocketSessionHandle {
        final AtomicBoolean open = new AtomicBoolean(true);
        final AtomicBoolean closed = new AtomicBoolean(false);
        private final List<String> sentMessages;

        MockSession(List<String> sentMessages) {
            this.sentMessages = sentMessages;
        }

        @Override
        public boolean sendText(String text) {
            if (!open.get()) {
                return false;
            }
            sentMessages.add(text);
            return true;
        }

        @Override
        public void closeNormal(String reason) {
            open.set(false);
            closed.set(true);
        }

        @Override
        public boolean isOpen() {
            return open.get();
        }
    }

    /**
     * Minimal in-JVM RESP2 TCP mock server supporting PING, SET EX, GET, and TTL for wire-level
     * Redis transport verification without external Docker dependency.
     */
    private static final class MiniRespRedisServer implements AutoCloseable {
        private final ServerSocket serverSocket;
        private final Thread acceptThread;
        private final Map<String, String> values = new ConcurrentHashMap<>();
        private final Map<String, Long> ttls = new ConcurrentHashMap<>();
        private volatile boolean running = true;

        MiniRespRedisServer() throws IOException {
            this.serverSocket = new ServerSocket(0);
            this.acceptThread = new Thread(this::acceptLoop, "mini-resp-redis");
            this.acceptThread.setDaemon(true);
            this.acceptThread.start();
        }

        int port() {
            return serverSocket.getLocalPort();
        }

        void expireAllNow() {
            values.clear();
            ttls.clear();
        }

        private void acceptLoop() {
            while (running && !serverSocket.isClosed()) {
                try (Socket client = serverSocket.accept()) {
                    InputStream in = new BufferedInputStream(client.getInputStream());
                    OutputStream out = client.getOutputStream();
                    List<String> args = readRespArray(in);
                    if (args.isEmpty()) {
                        continue;
                    }
                    String cmd = args.get(0).toUpperCase();
                    switch (cmd) {
                        case "PING" -> out.write("+PONG\r\n".getBytes(StandardCharsets.US_ASCII));
                        case "SET" -> {
                            String key = args.get(1);
                            String val = args.get(2);
                            values.put(key, val);
                            if (args.size() >= 5 && "EX".equalsIgnoreCase(args.get(3))) {
                                ttls.put(key, Long.parseLong(args.get(4)));
                            }
                            out.write("+OK\r\n".getBytes(StandardCharsets.US_ASCII));
                        }
                        case "GET" -> {
                            String val = values.get(args.get(1));
                            if (val == null) {
                                out.write("$-1\r\n".getBytes(StandardCharsets.UTF_8));
                            } else {
                                byte[] bytes = val.getBytes(StandardCharsets.UTF_8);
                                out.write(("$" + bytes.length + "\r\n").getBytes(StandardCharsets.US_ASCII));
                                out.write(bytes);
                                out.write("\r\n".getBytes(StandardCharsets.US_ASCII));
                            }
                        }
                        case "TTL" -> {
                            Long ttl = ttls.get(args.get(1));
                            out.write((":" + (ttl != null ? ttl : -2L) + "\r\n").getBytes(StandardCharsets.US_ASCII));
                        }
                        default -> out.write("-ERR unsupported command\r\n".getBytes(StandardCharsets.US_ASCII));
                    }
                    out.flush();
                } catch (IOException ignored) {
                    if (!running) {
                        break;
                    }
                }
            }
        }

        private static List<String> readRespArray(InputStream in) throws IOException {
            int star = in.read();
            if (star != '*') {
                return List.of();
            }
            int count = Integer.parseInt(readLine(in));
            List<String> parts = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                int dollar = in.read();
                if (dollar != '$') {
                    throw new IOException("Expected $");
                }
                int len = Integer.parseInt(readLine(in));
                byte[] bytes = in.readNBytes(len);
                in.read();
                in.read();
                parts.add(new String(bytes, StandardCharsets.UTF_8));
            }
            return parts;
        }

        private static String readLine(InputStream in) throws IOException {
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            int prev = -1;
            int c;
            while ((c = in.read()) != -1) {
                if (prev == '\r' && c == '\n') {
                    byte[] arr = buf.toByteArray();
                    return new String(arr, 0, arr.length - 1, StandardCharsets.UTF_8);
                }
                buf.write(c);
                prev = c;
            }
            return "";
        }

        @Override
        public void close() throws IOException {
            running = false;
            serverSocket.close();
        }
    }
}
