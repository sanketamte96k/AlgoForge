package com.algoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withTooManyRequests;

import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.exception.MarketDataUnavailableException;
import com.algoforge.config.MarketDataProperties;
import com.algoforge.entity.ExchangeConnectionEventEntity;
import com.algoforge.entity.ExchangeContractSpecEntity;
import com.algoforge.entity.ExchangeEntity;
import com.algoforge.entity.InstrumentEntity;
import com.algoforge.entity.MarketDataStreamStateEntity;
import com.algoforge.enums.AssetClass;
import com.algoforge.enums.ContractType;
import com.algoforge.enums.MarketDataChannelType;
import com.algoforge.enums.MarketDataStreamStatus;
import com.algoforge.enums.StrategyTimeframe;
import com.algoforge.repository.ExchangeConnectionEventRepository;
import com.algoforge.repository.ExchangeContractSpecRepository;
import com.algoforge.repository.ExchangeRepository;
import com.algoforge.repository.MarketDataStreamStateRepository;
import com.algoforge.service.marketdata.MarketDataInstrumentCatalog;
import com.algoforge.service.marketdata.MarketDataInstrumentRegistryService;
import com.algoforge.service.marketdata.delta.DeltaIndiaApiDtos.DeltaCandleBar;
import com.algoforge.service.marketdata.delta.DeltaIndiaApiDtos.DeltaProductSnapshot;
import com.algoforge.service.marketdata.delta.DeltaIndiaApiDtos.DeltaTickerSnapshot;
import com.algoforge.service.marketdata.delta.DeltaIndiaPublicRestClient;
import com.algoforge.service.marketdata.dto.MarketDataDtos.MarketDataSyncResponse;
import java.math.BigDecimal;
import java.net.SocketTimeoutException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.ObjectMapper;

/**
 * Deterministic unit tests for Phase 16.4.3.2 read-only Delta Exchange India public REST adapter,
 * strict UTC timestamp unit validation, BigDecimal normalization, and BTC/ETH/PAXG instrument
 * registry synchronization.
 */
class MarketDataAdapterAndRegistryUnitTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void instrumentCatalogEnforcesStrictAllowListForBtcEthPaxgOnly() {
        assertEquals(List.of("BTC", "ETH", "PAXG"), MarketDataInstrumentCatalog.approvedCanonicalSymbols());
        assertEquals(27L, MarketDataInstrumentCatalog.requireApprovedSymbol("btc").deltaProductId());
        assertEquals("BTCUSD", MarketDataInstrumentCatalog.requireApprovedSymbol(" BTC ").exchangeSymbol());
        assertEquals(3136L, MarketDataInstrumentCatalog.requireApprovedSymbol("eth").deltaProductId());
        assertEquals(123006L, MarketDataInstrumentCatalog.requireApprovedSymbol("PAXG").deltaProductId());

        BusinessRuleViolationException unsupported = assertThrows(
            BusinessRuleViolationException.class,
            () -> MarketDataInstrumentCatalog.requireApprovedSymbol("SOL")
        );
        assertEquals("UNSUPPORTED_INSTRUMENT", unsupported.getErrorCode());

        assertThrows(
            BusinessRuleViolationException.class,
            () -> MarketDataInstrumentCatalog.requireApprovedSymbol("BTCUSDT")
        );
        assertThrows(
            BusinessRuleViolationException.class,
            () -> MarketDataInstrumentCatalog.requireApprovedSymbol("   ")
        );
    }

    @Test
    void restClientFailsClosedWithoutNetworkWhenDisabled() {
        MarketDataProperties props = buildProperties(false);
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        DeltaIndiaPublicRestClient client = new DeltaIndiaPublicRestClient(props, builder.build(), objectMapper);

        MarketDataUnavailableException ex = assertThrows(
            MarketDataUnavailableException.class,
            () -> client.fetchTicker("BTC")
        );
        assertEquals("MARKET_DATA_DISABLED", ex.getErrorCode());
        assertThrows(MarketDataUnavailableException.class, client::fetchApprovedProducts);
        assertThrows(
            MarketDataUnavailableException.class,
            () -> client.fetchHistoricalCandles("BTC", StrategyTimeframe.H1, Instant.parse("2025-03-01T00:00:00Z"), Instant.parse("2025-03-01T02:00:00Z"))
        );
        server.verify();
    }

    @Test
    void restClientParsesMixedDecimalsNormalizesMicrosecondTimestampAndOmitsAuthHeaders() {
        MarketDataProperties props = buildProperties(true);
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        DeltaIndiaPublicRestClient client = new DeltaIndiaPublicRestClient(props, builder.build(), objectMapper);

        // Delta ticker JSON: mixed number & numeric strings; timestamp in Unix microseconds; static bogus `time` ignored
        String tickerJson = """
            {
              "success": true,
              "result": {
                "symbol": "BTCUSD",
                "product_id": 27,
                "time": "2020-01-01T00:00:00Z",
                "timestamp": 1741000000123456,
                "open": 92000.0,
                "high": 95100.5,
                "low": 91500.25,
                "close": 94250.5,
                "mark_price": "94248.10",
                "spot_price": "94240.00",
                "mark_change_24h": "-1.85",
                "volume": 18420.25,
                "turnover_usd": 1736000000.50,
                "oi": "4123.5",
                "funding_rate": "-0.00012",
                "quotes": {
                  "best_bid": "94250.0",
                  "best_ask": "94250.5"
                }
              }
            }
            """;

        server.expect(ExpectedCount.once(), requestTo("https://api.india.delta.exchange/v2/tickers/BTCUSD"))
            .andExpect(method(HttpMethod.GET))
            .andExpect(headerDoesNotExist("api-key"))
            .andExpect(headerDoesNotExist("signature"))
            .andExpect(headerDoesNotExist("Authorization"))
            .andRespond(withSuccess(tickerJson, MediaType.APPLICATION_JSON));

        DeltaTickerSnapshot snapshot = client.fetchTicker("BTC");
        server.verify();

        assertEquals("BTC", snapshot.canonicalSymbol());
        assertEquals("BTCUSD", snapshot.exchangeSymbol());
        assertEquals("USD", snapshot.quoteCurrency());
        assertEquals(0, new BigDecimal("94250.5").compareTo(snapshot.lastPrice()));
        assertEquals(0, new BigDecimal("94248.10").compareTo(snapshot.markPrice()));
        assertEquals(0, new BigDecimal("94240.00").compareTo(snapshot.spotPrice()));
        assertEquals(0, new BigDecimal("-1.85").compareTo(snapshot.change24hPct()));
        assertEquals(0, new BigDecimal("-0.00012").compareTo(snapshot.fundingRate()));
        assertEquals(0, new BigDecimal("94250.0").compareTo(snapshot.bestBid()));
        assertEquals(0, new BigDecimal("94250.5").compareTo(snapshot.bestAsk()));
        // 1741000000 seconds + 123456 microseconds
        assertEquals(Instant.ofEpochSecond(1741000000L, 123_456_000L), snapshot.exchangeTimestampUtc());
    }

    @Test
    void restClientRejectsOutOfUnitTimestampsForTickerAndCandles() {
        MarketDataProperties props = buildProperties(true);
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        DeltaIndiaPublicRestClient client = new DeltaIndiaPublicRestClient(props, builder.build(), objectMapper);

        // Seconds passed where microseconds expected
        String secondsTickerJson = """
            {"success":true,"result":{"symbol":"ETHUSD","timestamp":1741000000,"close":3100.0,"mark_price":"3100.5"}}
            """;
        server.expect(requestTo("https://api.india.delta.exchange/v2/tickers/ETHUSD"))
            .andRespond(withSuccess(secondsTickerJson, MediaType.APPLICATION_JSON));

        MarketDataUnavailableException tickerEx = assertThrows(
            MarketDataUnavailableException.class,
            () -> client.fetchTicker("ETH")
        );
        assertEquals("MARKET_DATA_INVALID_TIMESTAMP", tickerEx.getErrorCode());
        server.verify();
        server.reset();

        // Microseconds passed where seconds expected
        String microsCandleJson = """
            {"success":true,"result":[{"time":1741000000000000,"open":3100,"high":3120,"low":3090,"close":3110,"volume":10}]}
            """;
        server.expect(requestTo("https://api.india.delta.exchange/v2/history/candles?symbol=ETHUSD&resolution=1h&start=1740996000&end=1741003200"))
            .andRespond(withSuccess(microsCandleJson, MediaType.APPLICATION_JSON));

        MarketDataUnavailableException candleEx = assertThrows(
            MarketDataUnavailableException.class,
            () -> client.fetchHistoricalCandles(
                "ETH",
                StrategyTimeframe.H1,
                Instant.ofEpochSecond(1740996000L),
                Instant.ofEpochSecond(1741003200L)
            )
        );
        assertEquals("MARKET_DATA_INVALID_TIMESTAMP", candleEx.getErrorCode());
        server.verify();
    }

    @Test
    void restClientSortsReverseChronologicalCandlesAscendingAndHandlesEmptyResult() {
        MarketDataProperties props = buildProperties(true);
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        DeltaIndiaPublicRestClient client = new DeltaIndiaPublicRestClient(props, builder.build(), objectMapper);

        String reverseCandlesJson = """
            {
              "success": true,
              "result": [
                {"time": 1741003200, "open": 2910.0, "high": 2925.5, "low": 2905.0, "close": "2920.25", "volume": 120.5},
                {"time": 1740999600, "open": 2900.0, "high": 2915.0, "low": 2895.5, "close": "2910.00", "volume": 95.0}
              ]
            }
            """;
        server.expect(requestTo("https://api.india.delta.exchange/v2/history/candles?symbol=PAXGUSD&resolution=1h&start=1740999600&end=1741006800"))
            .andRespond(withSuccess(reverseCandlesJson, MediaType.APPLICATION_JSON));

        List<DeltaCandleBar> bars = client.fetchHistoricalCandles(
            "PAXG",
            StrategyTimeframe.H1,
            Instant.ofEpochSecond(1740999600L),
            Instant.ofEpochSecond(1741006800L)
        );
        assertEquals(2, bars.size());
        assertEquals(Instant.ofEpochSecond(1740999600L), bars.get(0).openTimeUtc());
        assertEquals(Instant.ofEpochSecond(1741003200L), bars.get(0).closeTimeUtc());
        assertEquals(Instant.ofEpochSecond(1741003200L), bars.get(1).openTimeUtc());
        assertEquals(0, new BigDecimal("2920.25").compareTo(bars.get(1).close()));
        server.verify();
        server.reset();

        String emptyCandlesJson = """
            {"success": true, "result": []}
            """;
        server.expect(requestTo("https://api.india.delta.exchange/v2/history/candles?symbol=PAXGUSD&resolution=1h&start=1741010400&end=1741014000"))
            .andRespond(withSuccess(emptyCandlesJson, MediaType.APPLICATION_JSON));

        List<DeltaCandleBar> emptyBars = client.fetchHistoricalCandles(
            "PAXG",
            StrategyTimeframe.H1,
            Instant.ofEpochSecond(1741010400L),
            Instant.ofEpochSecond(1741014000L)
        );
        assertTrue(emptyBars.isEmpty());
        server.verify();
    }

    @Test
    void restClientHandlesMalformedJsonRateLimitTransientRetryAndTimeouts() {
        MarketDataProperties props = buildProperties(true);
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        DeltaIndiaPublicRestClient client = new DeltaIndiaPublicRestClient(props, builder.build(), objectMapper);

        // 1. Malformed JSON -> immediate MARKET_DATA_INVALID_PAYLOAD (no retry)
        server.expect(ExpectedCount.once(), requestTo("https://api.india.delta.exchange/v2/tickers/BTCUSD"))
            .andRespond(withSuccess("{broken-json", MediaType.APPLICATION_JSON));
        MarketDataUnavailableException malformedEx = assertThrows(
            MarketDataUnavailableException.class,
            () -> client.fetchTicker("BTC")
        );
        assertEquals("MARKET_DATA_INVALID_PAYLOAD", malformedEx.getErrorCode());
        server.verify();
        server.reset();

        // 2. HTTP 429 -> MARKET_DATA_RATE_LIMITED (no retry)
        server.expect(ExpectedCount.once(), requestTo("https://api.india.delta.exchange/v2/tickers/BTCUSD"))
            .andRespond(withTooManyRequests());
        MarketDataUnavailableException rateEx = assertThrows(
            MarketDataUnavailableException.class,
            () -> client.fetchTicker("BTC")
        );
        assertEquals("MARKET_DATA_RATE_LIMITED", rateEx.getErrorCode());
        server.verify();
        server.reset();

        // 3. Transient 500 followed by 200 OK -> bounded retry succeeds
        String productsJson = """
            {
              "success": true,
              "result": [
                {
                  "id": 27,
                  "symbol": "BTCUSD",
                  "contract_type": "perpetual_futures",
                  "state": "live",
                  "trading_status": "operational",
                  "tick_size": 0.5,
                  "contract_value": "0.001",
                  "quoting_asset": {"symbol": "USD"},
                  "settling_asset": {"symbol": "USD"}
                }
              ]
            }
            """;
        server.expect(ExpectedCount.once(), requestTo("https://api.india.delta.exchange/v2/products"))
            .andRespond(withServerError());
        server.expect(ExpectedCount.once(), requestTo("https://api.india.delta.exchange/v2/products"))
            .andRespond(withSuccess(productsJson, MediaType.APPLICATION_JSON));

        List<DeltaProductSnapshot> products = client.fetchApprovedProducts();
        assertEquals(1, products.size());
        assertEquals(27L, products.getFirst().productId());
        server.verify();
        server.reset();

        // 4. Persistent network timeout -> fails after maxRetries+1 attempts with MARKET_DATA_UPSTREAM_UNAVAILABLE
        server.expect(ExpectedCount.times(3), requestTo("https://api.india.delta.exchange/v2/tickers/ETHUSD"))
            .andRespond(request -> {
                throw new ResourceAccessException("Read timed out", new SocketTimeoutException("Read timed out"));
            });
        MarketDataUnavailableException timeoutEx = assertThrows(
            MarketDataUnavailableException.class,
            () -> client.fetchTicker("ETH")
        );
        assertEquals("MARKET_DATA_UPSTREAM_UNAVAILABLE", timeoutEx.getErrorCode());
        server.verify();
    }

    @Test
    void registrySyncMarksOperationalProductsVerifiedAndDegradesMissingOrHaltedProductsSafely() {
        MarketDataProperties props = buildProperties(true);
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        DeltaIndiaPublicRestClient deltaClient = new DeltaIndiaPublicRestClient(props, builder.build(), objectMapper);

        ExchangeRepository exchangeRepo = mock(ExchangeRepository.class);
        ExchangeContractSpecRepository specRepo = mock(ExchangeContractSpecRepository.class);
        MarketDataStreamStateRepository streamRepo = mock(MarketDataStreamStateRepository.class);
        ExchangeConnectionEventRepository connRepo = mock(ExchangeConnectionEventRepository.class);
        TransactionTemplate txTemplate = new TransactionTemplate() {
            @Override
            public <T> T execute(TransactionCallback<T> action) {
                return action.doInTransaction(mock(TransactionStatus.class));
            }
        };

        ExchangeEntity deltaExchange = new ExchangeEntity();
        deltaExchange.setExchangeCode("DELTA_INDIA");
        deltaExchange.setDisplayName("Delta Exchange India");
        deltaExchange.setIsActive(Boolean.FALSE);

        ExchangeContractSpecEntity btcSpec = buildContractSpec(deltaExchange, "BTC", AssetClass.CRYPTO, "BTCUSD", 27L, "0.50", "0.001");
        ExchangeContractSpecEntity ethSpec = buildContractSpec(deltaExchange, "ETH", AssetClass.CRYPTO, "ETHUSD", 3136L, "0.05", "0.01");
        ExchangeContractSpecEntity paxgSpec = buildContractSpec(deltaExchange, "PAXG", AssetClass.COMMODITY_TOKEN, "PAXGUSD", 123006L, "0.01", "0.001");

        MarketDataStreamStateEntity btcStream = buildStreamState(deltaExchange, btcSpec.getInstrument());
        MarketDataStreamStateEntity ethStream = buildStreamState(deltaExchange, ethSpec.getInstrument());
        MarketDataStreamStateEntity paxgStream = buildStreamState(deltaExchange, paxgSpec.getInstrument());

        when(exchangeRepo.findByExchangeCode("DELTA_INDIA")).thenReturn(Optional.of(deltaExchange));
        when(specRepo.findActiveSpecsForExchangeAndSymbols("DELTA_INDIA", List.of("BTC", "ETH", "PAXG")))
            .thenReturn(List.of(btcSpec, ethSpec, paxgSpec));
        when(streamRepo.findByExchangeCodeAndChannelType("DELTA_INDIA", MarketDataChannelType.REST))
            .thenReturn(List.of(btcStream, ethStream, paxgStream));
        when(specRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(streamRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(connRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

        // BTC operational, ETH halted, PAXG omitted -> ETH & PAXG degraded cleanly, BTC verified, execution stays FALSE
        String partialProductsJson = """
            {
              "success": true,
              "result": [
                {
                  "id": 27,
                  "symbol": "BTCUSD",
                  "contract_type": "perpetual_futures",
                  "state": "live",
                  "trading_status": "operational",
                  "tick_size": "0.5",
                  "contract_value": "0.001",
                  "quoting_asset": {"symbol": "USD"},
                  "settling_asset": {"symbol": "USD"}
                },
                {
                  "id": 3136,
                  "symbol": "ETHUSD",
                  "contract_type": "perpetual_futures",
                  "state": "live",
                  "trading_status": "halted",
                  "tick_size": "0.05",
                  "contract_value": "0.01",
                  "quoting_asset": {"symbol": "USD"},
                  "settling_asset": {"symbol": "USD"}
                },
                {
                  "id": 999999,
                  "symbol": "SOLUSD",
                  "contract_type": "perpetual_futures",
                  "state": "live",
                  "trading_status": "operational",
                  "tick_size": "0.01",
                  "contract_value": "1",
                  "quoting_asset": {"symbol": "USD"},
                  "settling_asset": {"symbol": "USD"}
                }
              ]
            }
            """;

        server.expect(requestTo("https://api.india.delta.exchange/v2/products"))
            .andRespond(withSuccess(partialProductsJson, MediaType.APPLICATION_JSON));

        MarketDataInstrumentRegistryService service = new MarketDataInstrumentRegistryService(
            props, deltaClient, exchangeRepo, specRepo, streamRepo, connRepo, txTemplate
        );

        MarketDataSyncResponse response = service.syncAllInstruments();
        assertTrue(response.marketDataEnabled());
        assertEquals(1, response.verifiedCount());
        assertEquals(2, response.degradedCount());
        assertTrue(btcSpec.getSpecVerified());
        assertEquals(MarketDataStreamStatus.CONNECTED, btcStream.getStreamStatus());
        assertFalse(ethSpec.getSpecVerified());
        assertEquals(MarketDataStreamStatus.DEGRADED, ethStream.getStreamStatus());
        assertFalse(paxgSpec.getSpecVerified());
        assertEquals(MarketDataStreamStatus.DEGRADED, paxgStream.getStreamStatus());
        // Original verified decimal values for omitted PAXG remain untouched rather than zeroed/corrupted
        assertEquals(0, new BigDecimal("0.01").compareTo(paxgSpec.getTickSize()));
        assertFalse(deltaExchange.getIsActive());
        verify(connRepo, times(1)).save(any(ExchangeConnectionEventEntity.class));
        server.verify();
    }

    private static MarketDataProperties buildProperties(boolean enabled) {
        MarketDataProperties props = new MarketDataProperties();
        props.getDeltaIndia().setEnabled(enabled);
        props.getDeltaIndia().setRestBaseUrl("https://api.india.delta.exchange");
        props.getDeltaIndia().setConnectTimeout(Duration.ofSeconds(2));
        props.getDeltaIndia().setReadTimeout(Duration.ofSeconds(3));
        props.getDeltaIndia().setMaxRetries(2);
        props.getDeltaIndia().setInitialBackoff(Duration.ZERO);
        props.getDeltaIndia().setMinRequestIntervalMs(0);
        props.getDeltaIndia().setTickerStaleThresholdSeconds(60);
        return props;
    }

    private static ExchangeContractSpecEntity buildContractSpec(
        ExchangeEntity exchange,
        String symbol,
        AssetClass assetClass,
        String exchangeSymbol,
        long productId,
        String tickSize,
        String contractValue
    ) {
        InstrumentEntity inst = new InstrumentEntity();
        inst.setExternalUuid(UUID.randomUUID());
        inst.setSymbol(symbol);
        inst.setAssetName(symbol);
        inst.setAssetClass(assetClass);
        inst.setIsSupported(Boolean.TRUE);

        ExchangeContractSpecEntity spec = new ExchangeContractSpecEntity();
        spec.setExternalUuid(UUID.randomUUID());
        spec.setExchange(exchange);
        spec.setInstrument(inst);
        spec.setExchangeSymbol(exchangeSymbol);
        spec.setExchangeProductId(productId);
        spec.setContractType(ContractType.LINEAR);
        spec.setQuoteCurrency("USD");
        spec.setSettlementCurrency("USD");
        spec.setTickSize(new BigDecimal(tickSize));
        spec.setContractMultiplier(new BigDecimal(contractValue));
        spec.setSpecVerified(Boolean.FALSE);
        return spec;
    }

    private static MarketDataStreamStateEntity buildStreamState(
        ExchangeEntity exchange,
        InstrumentEntity instrument
    ) {
        MarketDataStreamStateEntity state = new MarketDataStreamStateEntity();
        state.setExternalUuid(UUID.randomUUID());
        state.setExchange(exchange);
        state.setInstrument(instrument);
        state.setChannelType(MarketDataChannelType.REST);
        state.setTimeframeCode("ALL");
        state.setStreamStatus(MarketDataStreamStatus.DISCONNECTED);
        state.setConsecutiveFailures(0);
        return state;
    }
}
