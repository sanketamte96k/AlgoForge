package com.algoforge.service.execution.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.entity.InstrumentEntity;
import com.algoforge.entity.PaperMarketDataHealthEntity;
import com.algoforge.enums.AssetClass;
import com.algoforge.enums.PaperFeedHealthStatus;
import com.algoforge.repository.InstrumentRepository;
import com.algoforge.repository.PaperMarketDataHealthRepository;
import com.algoforge.repository.ServiceHealthEventRepository;
import com.algoforge.service.execution.paper.dto.PaperOperationsDtos.InstrumentFeedHealthItem;
import com.algoforge.service.execution.paper.dto.PaperOperationsDtos.MarketDataHealthSummaryResponse;
import com.algoforge.service.execution.paper.dto.PaperOperationsDtos.RecordMarketObservationRequest;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Deterministic unit tests for LOW-4: persisted HEALTHY rows must NOT authorize new entries after a
 * fast restart until a fresh, valid, monotonically ordered observation arrives in the new runtime.
 */
class PaperMarketDataHealthRestartUnitTest {

    private MutableUtcClock mutableClock;
    private Map<Long, PaperMarketDataHealthEntity> inMemoryStore;
    private PaperMarketDataHealthRepository healthRepository;
    private InstrumentRepository instrumentRepository;
    private ServiceHealthEventRepository serviceHealthEventRepository;
    private PaperOperationalNotificationService notificationService;
    private PaperEvidenceCollectionService evidenceService;

    private InstrumentEntity btc;
    private InstrumentEntity eth;
    private InstrumentEntity paxg;

    @BeforeEach
    void setup() {
        mutableClock = new MutableUtcClock(Instant.parse("2026-12-10T10:00:00Z"));
        inMemoryStore = new ConcurrentHashMap<>();

        healthRepository = mock(PaperMarketDataHealthRepository.class);
        instrumentRepository = mock(InstrumentRepository.class);
        serviceHealthEventRepository = mock(ServiceHealthEventRepository.class);
        notificationService = mock(PaperOperationalNotificationService.class);
        evidenceService = mock(PaperEvidenceCollectionService.class);

        btc = makeInstrument(1L, "BTC", AssetClass.CRYPTO);
        eth = makeInstrument(2L, "ETH", AssetClass.CRYPTO);
        paxg = makeInstrument(3L, "PAXG", AssetClass.COMMODITY_TOKEN);

        when(instrumentRepository.findBySymbol(eq("BTC"))).thenReturn(Optional.of(btc));
        when(instrumentRepository.findBySymbol(eq("BTCUSD"))).thenReturn(Optional.of(btc));
        when(instrumentRepository.findBySymbol(eq("ETH"))).thenReturn(Optional.of(eth));
        when(instrumentRepository.findBySymbol(eq("ETHUSD"))).thenReturn(Optional.of(eth));
        when(instrumentRepository.findBySymbol(eq("PAXG"))).thenReturn(Optional.of(paxg));
        when(instrumentRepository.findBySymbol(eq("PAXGUSD"))).thenReturn(Optional.of(paxg));

        when(healthRepository.findByInstrumentIdForUpdate(any())).thenAnswer(inv -> {
            Long id = inv.getArgument(0);
            return Optional.ofNullable(inMemoryStore.get(id));
        });
        when(healthRepository.findByInstrument_Id(any())).thenAnswer(inv -> {
            Long id = inv.getArgument(0);
            return Optional.ofNullable(inMemoryStore.get(id));
        });
        when(healthRepository.findAllByOrderByInstrumentSymbolAsc(any(Pageable.class))).thenAnswer(inv ->
            new PageImpl<>(List.copyOf(inMemoryStore.values()))
        );
        when(healthRepository.saveAndFlush(any(PaperMarketDataHealthEntity.class))).thenAnswer(inv -> {
            PaperMarketDataHealthEntity entity = inv.getArgument(0);
            inMemoryStore.put(entity.getInstrument().getId(), entity);
            return entity;
        });
    }

    private PaperMarketDataHealthService newServiceInstance() {
        return new PaperMarketDataHealthService(
            healthRepository,
            instrumentRepository,
            serviceHealthEventRepository,
            notificationService,
            evidenceService,
            mutableClock,
            60L
        );
    }

    @Test
    void fastRestartImmediatelyAfterHealthyBlocksUntilFreshOrderedObservationPerInstrument() {
        PaperMarketDataHealthService preRestart = newServiceInstance();
        Instant t0 = mutableClock.instant().minusSeconds(1);

        // Pre-restart normal operation marks BTC, ETH, PAXG HEALTHY
        preRestart.recordObservation(obs("BTCUSD", "50000", "50010", "50005", t0), null, 1L, "pre-btc");
        preRestart.recordObservation(obs("ETHUSD", "2500", "2502", "2501", t0), null, 1L, "pre-eth");
        preRestart.recordObservation(obs("PAXGUSD", "2650", "2652", "2651", t0), null, 1L, "pre-paxg");
        preRestart.assertHealthyForEntry(btc);
        preRestart.assertHealthyForEntry(eth);
        preRestart.assertHealthyForEntry(paxg);

        // Simulate immediate restart at exact same instant (0ms elapsed -> < 60s threshold)
        PaperMarketDataHealthService postRestart = newServiceInstance();

        // 1. No new observation after fast restart -> all 3 MUST block entries despite DB HEALTHY row
        for (InstrumentEntity inst : List.of(btc, eth, paxg)) {
            BusinessRuleViolationException ex = assertThrows(
                BusinessRuleViolationException.class,
                () -> postRestart.assertHealthyForEntry(inst)
            );
            assertEquals("MARKET_DATA_UNSAFE_FOR_ENTRY", ex.getErrorCode());
        }
        MarketDataHealthSummaryResponse immediateSummary = postRestart.getHealthSummary();
        assertFalse(immediateSummary.overallHealthyForEntries());
        assertTrue(immediateSummary.instruments().stream().noneMatch(InstrumentFeedHealthItem::entryPermitted));
        assertTrue(postRestart.findLatestValidMarkPrice(btc.getId()).isPresent()); // Position valuation/close unaffected

        // 2. Duplicate observation after restart must NOT recover the feed AND DTO must reflect entryPermitted=false
        InstrumentFeedHealthItem dupItem = postRestart.recordObservation(
            obs("BTCUSD", "50000", "50010", "50005", t0), null, 1L, "dup-btc"
        );
        assertFalse(dupItem.entryPermitted());
        assertEquals(PaperFeedHealthStatus.UNKNOWN, dupItem.healthStatus());
        assertThrows(BusinessRuleViolationException.class, () -> postRestart.assertHealthyForEntry(btc));
        assertEquals(1, inMemoryStore.get(btc.getId()).getDuplicateCount());

        // 3. Out-of-order observation after restart must NOT recover the feed AND DTO must reflect entryPermitted=false
        InstrumentFeedHealthItem oooItem = postRestart.recordObservation(
            obs("BTCUSD", "49990", "50000", "49995", t0.minusSeconds(5)), null, 1L, "ooo-btc"
        );
        assertFalse(oooItem.entryPermitted());
        assertEquals(PaperFeedHealthStatus.UNKNOWN, oooItem.healthStatus());
        assertThrows(BusinessRuleViolationException.class, () -> postRestart.assertHealthyForEntry(btc));
        assertEquals(1, inMemoryStore.get(btc.getId()).getOutOfOrderCount());

        // 4. Fresh valid observation for BTCUSD recovers ONLY BTC independently; ETH & PAXG remain blocked
        mutableClock.advanceSeconds(2);
        Instant t1 = mutableClock.instant().minusSeconds(1);
        InstrumentFeedHealthItem btcRecovered = postRestart.recordObservation(
            obs("BTCUSD", "50100", "50110", "50105", t1), null, 1L, "fresh-btc"
        );
        assertTrue(btcRecovered.entryPermitted());
        assertEquals(PaperFeedHealthStatus.HEALTHY, btcRecovered.healthStatus());
        postRestart.assertHealthyForEntry(btc);
        assertThrows(BusinessRuleViolationException.class, () -> postRestart.assertHealthyForEntry(eth));
        assertThrows(BusinessRuleViolationException.class, () -> postRestart.assertHealthyForEntry(paxg));
        assertFalse(postRestart.getHealthSummary().overallHealthyForEntries());

        // 5. ETHUSD and PAXGUSD recover independently on their own fresh valid observations
        postRestart.recordObservation(obs("ETHUSD", "2510", "2512", "2511", t1), null, 1L, "fresh-eth");
        postRestart.assertHealthyForEntry(eth);
        assertThrows(BusinessRuleViolationException.class, () -> postRestart.assertHealthyForEntry(paxg));

        postRestart.recordObservation(obs("PAXGUSD", "2660", "2662", "2661", t1), null, 1L, "fresh-paxg");
        postRestart.assertHealthyForEntry(paxg);
        assertTrue(postRestart.getHealthSummary().overallHealthyForEntries());
    }

    @Test
    void restartAfterStaleThresholdBlocksAndRejectsStalePostRestartReplay() {
        PaperMarketDataHealthService preRestart = newServiceInstance();
        Instant t0 = mutableClock.instant();
        preRestart.recordObservation(obs("BTCUSD", "50000", "50010", "50005", t0), null, 1L, "pre-btc");
        preRestart.assertHealthyForEntry(btc);

        // Advance clock beyond 60s stale threshold and restart
        mutableClock.advanceSeconds(120);
        PaperMarketDataHealthService postRestart = newServiceInstance();

        assertThrows(BusinessRuleViolationException.class, () -> postRestart.assertHealthyForEntry(btc));
        InstrumentFeedHealthItem btcItem = postRestart.getHealthSummary().instruments().stream()
            .filter(i -> "BTC".equals(i.instrumentSymbol()))
            .findFirst()
            .orElseThrow();
        assertTrue(btcItem.stale());
        assertFalse(btcItem.entryPermitted());

        // Stale old exchange timestamp arriving after restart stays STALE & blocked
        InstrumentFeedHealthItem staleReplay = postRestart.recordObservation(
            obs("BTCUSD", "50010", "50020", "50015", t0.plusSeconds(1)), null, 1L, "stale-replay"
        );
        assertEquals(PaperFeedHealthStatus.STALE, staleReplay.healthStatus());
        assertFalse(staleReplay.entryPermitted());
        assertThrows(BusinessRuleViolationException.class, () -> postRestart.assertHealthyForEntry(btc));

        // Fresh observation recovers cleanly
        Instant tFresh = mutableClock.instant().minusSeconds(1);
        InstrumentFeedHealthItem recovered = postRestart.recordObservation(
            obs("BTCUSD", "50200", "50210", "50205", tFresh), null, 1L, "fresh-after-stale"
        );
        assertTrue(recovered.entryPermitted());
        postRestart.assertHealthyForEntry(btc);
    }

    private static RecordMarketObservationRequest obs(
        String symbol, String bid, String ask, String mark, Instant exchangeTs
    ) {
        return new RecordMarketObservationRequest(
            symbol,
            new BigDecimal(bid),
            new BigDecimal(ask),
            new BigDecimal(mark),
            exchangeTs,
            null,
            false,
            null
        );
    }

    private static InstrumentEntity makeInstrument(Long id, String symbol, AssetClass assetClass) {
        InstrumentEntity e = new InstrumentEntity();
        ReflectionTestUtils.setField(e, "id", id);
        e.setExternalUuid(UUID.randomUUID());
        e.setSymbol(symbol);
        e.setAssetName(symbol);
        e.setAssetClass(assetClass);
        e.setIsSupported(Boolean.TRUE);
        return e;
    }

    private static final class MutableUtcClock extends Clock {
        private final AtomicReference<Instant> now;

        private MutableUtcClock(Instant initial) {
            this.now = new AtomicReference<>(initial);
        }

        void advanceSeconds(long seconds) {
            now.updateAndGet(cur -> cur.plusSeconds(seconds));
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now.get();
        }
    }
}
