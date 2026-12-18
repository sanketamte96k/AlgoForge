package com.algoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.config.MarketDataProperties;
import com.algoforge.entity.HistoricalCandleEntity;
import com.algoforge.enums.HistoricalDataJobStatus;
import com.algoforge.enums.StrategyTimeframe;
import com.algoforge.service.marketdata.MarketDataInstrumentCatalog;
import com.algoforge.service.marketdata.MarketDataInstrumentCatalog.ApprovedInstrumentSpec;
import com.algoforge.service.marketdata.delta.DeltaIndiaApiDtos.DeltaCandleBar;
import com.algoforge.service.marketdata.delta.DeltaIndiaApiDtos.DeltaCandleBatchResult;
import com.algoforge.service.marketdata.delta.DeltaIndiaPublicRestClient;
import com.algoforge.service.marketdata.historical.HistoricalCandleValidationService;
import com.algoforge.service.marketdata.historical.HistoricalCandleValidationService.CandleBarValidationResult;
import com.algoforge.service.marketdata.historical.HistoricalCandleValidationService.NormalizedTimeRange;
import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.ObjectMapper;

/**
 * Pure unit tests for Phase 16.4.3.4 historical candle validation, timeframe mapping, UTC boundary
 * alignment, 4,000-bar batch window validation, per-bar corrupt rejection, empty responses, and
 * OHLCV conflict detection.
 */
class HistoricalIngestionUnitTest {

    private final HistoricalCandleValidationService validationService = new HistoricalCandleValidationService();
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void validatesSupportedTimeframesAndRejectsUnsupportedInstrumentsOrRanges() {
        assertEquals(60L, MarketDataInstrumentCatalog.durationSeconds(StrategyTimeframe.M1));
        assertEquals(300L, MarketDataInstrumentCatalog.durationSeconds(StrategyTimeframe.M5));
        assertEquals(900L, MarketDataInstrumentCatalog.durationSeconds(StrategyTimeframe.M15));
        assertEquals(1800L, MarketDataInstrumentCatalog.durationSeconds(StrategyTimeframe.M30));
        assertEquals(3600L, MarketDataInstrumentCatalog.durationSeconds(StrategyTimeframe.H1));
        assertEquals(14400L, MarketDataInstrumentCatalog.durationSeconds(StrategyTimeframe.H4));
        assertEquals(86400L, MarketDataInstrumentCatalog.durationSeconds(StrategyTimeframe.D1));

        assertThrows(BusinessRuleViolationException.class, () -> validationService.requireApprovedInstrument("SOL"));
        assertThrows(BusinessRuleViolationException.class, () -> validationService.requireSupportedTimeframe("2h"));

        assertThrows(
            BusinessRuleViolationException.class,
            () -> validationService.validateAndNormalizeRange(
                Instant.parse("2026-01-02T00:00:00Z"),
                Instant.parse("2026-01-01T00:00:00Z"),
                StrategyTimeframe.H1,
                366
            )
        );
        assertThrows(
            BusinessRuleViolationException.class,
            () -> validationService.validateAndNormalizeRange(
                Instant.parse("2024-01-01T00:00:00Z"),
                Instant.parse("2026-01-01T00:00:00Z"),
                StrategyTimeframe.H1,
                366
            )
        );

        NormalizedTimeRange normalized = validationService.validateAndNormalizeRange(
            Instant.parse("2026-03-01T00:15:10.500Z"),
            Instant.parse("2026-03-01T02:20:00Z"),
            StrategyTimeframe.H1,
            366
        );
        assertEquals(Instant.parse("2026-03-01T00:00:00Z"), normalized.rangeStartUtc());
        assertEquals(Instant.parse("2026-03-01T03:00:00Z"), normalized.rangeEndUtc());
    }

    @Test
    void enforcesClosedCandleCutoffAndBarInvariantsAndConflictDetection() {
        ApprovedInstrumentSpec btc = validationService.requireApprovedInstrument("BTC");
        Instant winStart = Instant.parse("2026-03-01T00:00:00Z");
        Instant winEnd = Instant.parse("2026-03-01T04:00:00Z");
        Instant now = Instant.parse("2026-03-01T02:30:00Z");

        // At 02:30:00Z, only 00:00 and 01:00 closed; 02:00-03:00 is still open!
        assertEquals(Instant.parse("2026-03-01T02:00:00Z"), validationService.effectiveClosedEndUtc(winEnd, StrategyTimeframe.H1, now));
        assertEquals(2L, validationService.countExpectedClosedCandles(winStart, winEnd, StrategyTimeframe.H1, now));

        DeltaCandleBar validClosed = new DeltaCandleBar(
            "BTC", "BTCUSD", StrategyTimeframe.H1,
            Instant.parse("2026-03-01T01:00:00Z"),
            Instant.parse("2026-03-01T02:00:00Z"),
            new BigDecimal("85000.00"), new BigDecimal("85500.00"),
            new BigDecimal("84900.00"), new BigDecimal("85200.00"),
            new BigDecimal("12.50")
        );
        CandleBarValidationResult accepted = validationService.validateBarForPersistence(
            validClosed, btc, StrategyTimeframe.H1, winStart, winEnd, now
        );
        assertTrue(accepted.valid());
        assertTrue(accepted.closed());

        DeltaCandleBar openLiveBar = new DeltaCandleBar(
            "BTC", "BTCUSD", StrategyTimeframe.H1,
            Instant.parse("2026-03-01T02:00:00Z"),
            Instant.parse("2026-03-01T03:00:00Z"),
            new BigDecimal("85200.00"), new BigDecimal("85300.00"),
            new BigDecimal("85100.00"), new BigDecimal("85250.00"),
            new BigDecimal("4.00")
        );
        CandleBarValidationResult unclosedRejected = validationService.validateBarForPersistence(
            openLiveBar, btc, StrategyTimeframe.H1, winStart, winEnd, now
        );
        assertFalse(unclosedRejected.valid());

        DeltaCandleBar brokenOhlc = new DeltaCandleBar(
            "BTC", "BTCUSD", StrategyTimeframe.H1,
            Instant.parse("2026-03-01T00:00:00Z"),
            Instant.parse("2026-03-01T01:00:00Z"),
            new BigDecimal("85000.00"), new BigDecimal("84900.00"),
            new BigDecimal("84800.00"), new BigDecimal("85100.00"),
            new BigDecimal("5.0")
        );
        assertFalse(validationService.validateBarForPersistence(
            brokenOhlc, btc, StrategyTimeframe.H1, winStart, winEnd, now
        ).valid());

        // Duplicate equality ignores scale differences, detects real OHLCV discrepancy
        HistoricalCandleEntity stored = new HistoricalCandleEntity();
        stored.setOpenPrice(new BigDecimal("85000.00000000"));
        stored.setHighPrice(new BigDecimal("85500.00000000"));
        stored.setLowPrice(new BigDecimal("84900.00000000"));
        stored.setClosePrice(new BigDecimal("85200.00000000"));
        stored.setVolume(new BigDecimal("12.500000000000"));
        assertFalse(validationService.hasConflictingOhlcv(stored, validClosed));

        DeltaCandleBar conflicting = new DeltaCandleBar(
            "BTC", "BTCUSD", StrategyTimeframe.H1,
            validClosed.openTimeUtc(), validClosed.closeTimeUtc(),
            validClosed.open(), validClosed.high(), validClosed.low(),
            new BigDecimal("85299.99"), validClosed.volume()
        );
        assertTrue(validationService.hasConflictingOhlcv(stored, conflicting));
    }

    @Test
    void restClientBatchSeparatesValidSortedBarsFromInvalidBarsAndHandlesEmptyResult() {
        assertEquals(4000, DeltaIndiaPublicRestClient.MAX_CANDLES_PER_REST_CALL);

        MarketDataProperties props = new MarketDataProperties();
        props.getDeltaIndia().setEnabled(true);
        props.getDeltaIndia().setRestBaseUrl("https://api.india.delta.exchange");
        props.getDeltaIndia().setMinRequestIntervalMs(0);

        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        DeltaIndiaPublicRestClient client = new DeltaIndiaPublicRestClient(props, builder.build(), objectMapper);

        Instant from = Instant.ofEpochSecond(1741000000L - (1741000000L % 3600L)); // aligned H1
        Instant t1 = from.plusSeconds(3600L);
        Instant t2 = from.plusSeconds(7200L);

        // Unaligned bar + broken high<low + valid reverse-chronological bars
        String payload = """
            {
              "success": true,
              "result": [
                {"time": %d, "open": 3010.0, "high": 3020.0, "low": 3005.0, "close": 3015.0, "volume": 100.0},
                {"time": %d, "open": 3000.0, "high": 2990.0, "low": 2995.0, "close": 3000.0, "volume": 10.0},
                {"time": %d, "open": 2990.0, "high": 3000.0, "low": 2985.0, "close": 2995.0, "volume": 5.0},
                {"time": %d, "open": 3000.0, "high": 3015.0, "low": 2995.0, "close": 3010.0, "volume": 80.0}
              ]
            }
            """.formatted(
            t1.getEpochSecond(),
            from.getEpochSecond(),
            from.getEpochSecond() + 123L,
            from.getEpochSecond()
        );

        server.expect(method(HttpMethod.GET))
            .andExpect(requestTo(
                "https://api.india.delta.exchange/v2/history/candles?symbol=ETHUSD&resolution=1h&start="
                    + from.getEpochSecond() + "&end=" + t2.getEpochSecond()
            ))
            .andExpect(headerDoesNotExist("Authorization"))
            .andExpect(headerDoesNotExist("api-key"))
            .andRespond(withSuccess(payload, MediaType.APPLICATION_JSON));

        DeltaCandleBatchResult batch = client.fetchHistoricalCandleBatch("ETH", StrategyTimeframe.H1, from, t2);
        assertEquals(4, batch.rawCount());
        assertEquals(2, batch.rejectedCount());
        assertFalse(batch.upstreamEmpty());
        assertEquals(2, batch.validBars().size());
        assertEquals(from, batch.validBars().get(0).openTimeUtc());
        assertEquals(t1, batch.validBars().get(1).openTimeUtc());
        server.verify();

        server.reset();
        server.expect(method(HttpMethod.GET))
            .andRespond(withSuccess("{\"success\":true,\"result\":[]}", MediaType.APPLICATION_JSON));

        DeltaCandleBatchResult empty = client.fetchHistoricalCandleBatch("PAXG", StrategyTimeframe.H1, from, t2);
        assertEquals(0, empty.rawCount());
        assertEquals(0, empty.rejectedCount());
        assertTrue(empty.upstreamEmpty());
        assertTrue(empty.validBars().isEmpty());
        assertNotNull(empty.rejectionReasons());
        server.verify();
    }

    @Test
    void enforcesJobStatusClassificationHelpers() {
        assertTrue(HistoricalDataJobStatus.CREATED.isActiveOrPending());
        assertTrue(HistoricalDataJobStatus.QUEUED.isActiveOrPending());
        assertTrue(HistoricalDataJobStatus.RUNNING.isActiveOrPending());
        assertTrue(HistoricalDataJobStatus.PAUSED.isActiveOrPending());
        assertFalse(HistoricalDataJobStatus.COMPLETED.isActiveOrPending());

        assertTrue(HistoricalDataJobStatus.COMPLETED.isTerminal());
        assertTrue(HistoricalDataJobStatus.COMPLETED_WITH_GAPS.isTerminal());
        assertTrue(HistoricalDataJobStatus.FAILED.isTerminal());
        assertTrue(HistoricalDataJobStatus.CANCELLED.isTerminal());
        assertFalse(HistoricalDataJobStatus.PAUSED.isTerminal());
    }
}
