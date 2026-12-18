package com.algoforge.service.execution.paper;

import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.entity.InstrumentEntity;
import com.algoforge.entity.PaperMarketDataHealthEntity;
import com.algoforge.entity.PortfolioEntity;
import com.algoforge.entity.ServiceHealthEventEntity;
import com.algoforge.enums.AccountScope;
import com.algoforge.enums.OperationalAlertSeverity;
import com.algoforge.enums.PaperFeedHealthStatus;
import com.algoforge.enums.ServiceHealthStatus;
import com.algoforge.repository.InstrumentRepository;
import com.algoforge.repository.PaperMarketDataHealthRepository;
import com.algoforge.repository.ServiceHealthEventRepository;
import com.algoforge.service.execution.paper.dto.PaperOperationsDtos.InstrumentFeedHealthItem;
import com.algoforge.service.execution.paper.dto.PaperOperationsDtos.MarketDataHealthSummaryResponse;
import com.algoforge.service.execution.paper.dto.PaperOperationsDtos.RecordMarketObservationRequest;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Workstream B: Market data quality and freshness monitor for approved BTC, ETH, and PAXG paper
 * feeds. Enforces fail-closed gating when feeds are in OUTAGE, INVALID, or STALE state and
 * emits operational alerts &amp; audit evidence on outages and explicit recoveries.
 */
@Service
public class PaperMarketDataHealthService {

    private static final List<String> CANONICAL_BASES = List.of("BTC", "ETH", "PAXG");
    private static final Map<String, String> EXACT_CANONICAL_MAP = Map.of(
        "BTC", "BTC",
        "BTCUSD", "BTC",
        "ETH", "ETH",
        "ETHUSD", "ETH",
        "PAXG", "PAXG",
        "PAXGUSD", "PAXG"
    );
    private static final Set<PaperFeedHealthStatus> UNSAFE_FEED_STATUSES = Set.of(
        PaperFeedHealthStatus.UNKNOWN,
        PaperFeedHealthStatus.OUTAGE,
        PaperFeedHealthStatus.STALE,
        PaperFeedHealthStatus.INVALID
    );

    private final PaperMarketDataHealthRepository healthRepository;
    private final InstrumentRepository instrumentRepository;
    private final ServiceHealthEventRepository serviceHealthEventRepository;
    private final PaperOperationalNotificationService notificationService;
    private final PaperEvidenceCollectionService evidenceService;
    private final PaperMarketDataInstanceCoordinator instanceCoordinator;
    private final Clock utcClock;
    private final long staleThresholdSeconds;
    // Empty at every JVM/bean boot: persisted HEALTHY rows alone never prove post-restart freshness.
    private final Map<Long, Instant> runtimeConfirmedExchangeTsByInstrumentId = new ConcurrentHashMap<>();

    public PaperMarketDataHealthService(
        PaperMarketDataHealthRepository healthRepository,
        InstrumentRepository instrumentRepository,
        ServiceHealthEventRepository serviceHealthEventRepository,
        PaperOperationalNotificationService notificationService,
        PaperEvidenceCollectionService evidenceService,
        Clock utcClock,
        long staleThresholdSeconds
    ) {
        this(
            healthRepository,
            instrumentRepository,
            serviceHealthEventRepository,
            notificationService,
            evidenceService,
            PaperMarketDataInstanceCoordinator.standaloneForTests(),
            utcClock,
            staleThresholdSeconds
        );
    }

    @Autowired
    public PaperMarketDataHealthService(
        PaperMarketDataHealthRepository healthRepository,
        InstrumentRepository instrumentRepository,
        ServiceHealthEventRepository serviceHealthEventRepository,
        PaperOperationalNotificationService notificationService,
        PaperEvidenceCollectionService evidenceService,
        PaperMarketDataInstanceCoordinator instanceCoordinator,
        Clock utcClock,
        @Value("${algoforge.paper.max-market-data-age-seconds:60}") long staleThresholdSeconds
    ) {
        this.healthRepository = healthRepository;
        this.instrumentRepository = instrumentRepository;
        this.serviceHealthEventRepository = serviceHealthEventRepository;
        this.notificationService = notificationService;
        this.evidenceService = evidenceService;
        this.instanceCoordinator = instanceCoordinator != null
            ? instanceCoordinator
            : PaperMarketDataInstanceCoordinator.standaloneForTests();
        this.utcClock = utcClock;
        this.staleThresholdSeconds = staleThresholdSeconds > 0 ? staleThresholdSeconds : 60L;
        this.instanceCoordinator.registerLeaseTakeoverResetCallback(runtimeConfirmedExchangeTsByInstrumentId::clear);
    }

    @Transactional
    @PreAuthorize("hasAnyAuthority('PAPER_TRADE_EXECUTE','SYSTEM_MONITOR_READ')")
    public InstrumentFeedHealthItem recordObservation(
        RecordMarketObservationRequest request,
        PortfolioEntity optionalPortfolio,
        Long actorUserId,
        String correlationId
    ) {
        Instant nowUtc = utcClock.instant().truncatedTo(ChronoUnit.MICROS);
        Instant exchangeEventUtc = request.exchangeTimestampUtc().truncatedTo(ChronoUnit.MICROS);
        Instant ingestedAt = (request.ingestedAtUtc() != null ? request.ingestedAtUtc() : nowUtc)
            .truncatedTo(ChronoUnit.MICROS);
        String corrId = PaperTradingSupport.resolveCorrelationId(correlationId);

        if (optionalPortfolio != null) {
            if (optionalPortfolio.getAccountScope() != AccountScope.PAPER) {
                throw new BusinessRuleViolationException(
                    "PAPER_SCOPE_REQUIRED",
                    "Portfolio-scoped market observations strictly require a PAPER portfolio."
                );
            }
            PaperTradingSupport.enforcePortfolioOwner(
                optionalPortfolio,
                actorUserId,
                "You do not have permission to record market observations for another user's portfolio."
            );
        }

        InstrumentEntity instrument = resolveApprovedInstrument(request.instrumentSymbol());
        PaperTradingSupport.enforcePaperInstrument(instrument);
        String canonicalSymbol = toCanonicalSymbol(instrument.getSymbol());

        PaperMarketDataHealthEntity entity = healthRepository.findByInstrumentIdForUpdate(instrument.getId())
            .orElseGet(() -> createNewHealthRow(instrument, canonicalSymbol));

        boolean coordAuthorized = instanceCoordinator.inspectCoordinationStatus().authorizedForEntries();
        long startEpoch = instanceCoordinator.getAuthorizationEpoch();
        PaperFeedHealthStatus previousStatus = entity.getHealthStatus();
        boolean awaitingPostRestartConfirmation = previousStatus == PaperFeedHealthStatus.HEALTHY
            && !isRuntimeConfirmed(entity);
        long delayMs = Duration.between(exchangeEventUtc, ingestedAt).toMillis();

        if (Boolean.TRUE.equals(request.simulateOutage())) {
            clearRuntimeConfirmationAfterCommit(instrument.getId());
            entity.setHealthStatus(PaperFeedHealthStatus.OUTAGE);
            entity.setOutageCount(safeInt(entity.getOutageCount()) + 1);
            entity.setLastOutageUtc(nowUtc);
            entity.setLastIngestedUtc(ingestedAt);
            entity.setLastErrorDetail(PaperTradingSupport.truncate(
                request.reason() != null && !request.reason().isBlank()
                    ? request.reason().trim()
                    : "Market data feed outage reported for " + canonicalSymbol + ".",
                500
            ));
            PaperMarketDataHealthEntity saved = healthRepository.saveAndFlush(entity);
            persistServiceHealth(canonicalSymbol, ServiceHealthStatus.DOWN, delayMs, saved.getLastErrorDetail(), nowUtc);
            emitFeedOutageAlertAndEvidence(optionalPortfolio, actorUserId, canonicalSymbol, saved, corrId);
            return toItem(saved, nowUtc, false, coordAuthorized);
        }

        // Validate numeric prices, bid/ask spread, and future timestamps (tolerance 5 seconds)
        if (request.bidPrice().compareTo(BigDecimal.ZERO) <= 0
            || request.askPrice().compareTo(BigDecimal.ZERO) <= 0
            || request.markPrice().compareTo(BigDecimal.ZERO) <= 0
            || request.askPrice().compareTo(request.bidPrice()) < 0
            || exchangeEventUtc.isAfter(ingestedAt.plusSeconds(5))) {

            clearRuntimeConfirmationAfterCommit(instrument.getId());
            entity.setHealthStatus(PaperFeedHealthStatus.INVALID);
            entity.setInvalidCount(safeInt(entity.getInvalidCount()) + 1);
            entity.setLastIngestedUtc(ingestedAt);
            entity.setLastObservationDelayMs(delayMs);
            entity.setLastErrorDetail(PaperTradingSupport.truncate(
                "Invalid or future-dated market observation rejected for " + canonicalSymbol
                    + " (exchangeTs=" + exchangeEventUtc + ").",
                500
            ));
            PaperMarketDataHealthEntity saved = healthRepository.saveAndFlush(entity);
            persistServiceHealth(canonicalSymbol, ServiceHealthStatus.DEGRADED, delayMs, saved.getLastErrorDetail(), nowUtc);
            emitFeedOutageAlertAndEvidence(optionalPortfolio, actorUserId, canonicalSymbol, saved, corrId);
            return toItem(saved, nowUtc, false, coordAuthorized);
        }

        // Detect out-of-order and duplicate observations cleanly without regressing lastExchangeEventUtc
        Instant persistedLastExchangeUtc = entity.getLastExchangeEventUtc() != null
            ? entity.getLastExchangeEventUtc().truncatedTo(ChronoUnit.MICROS)
            : null;
        if (persistedLastExchangeUtc != null) {
            if (exchangeEventUtc.isBefore(persistedLastExchangeUtc)) {
                entity.setOutOfOrderCount(safeInt(entity.getOutOfOrderCount()) + 1);
                entity.setLastIngestedUtc(ingestedAt);
                entity.setLastErrorDetail(PaperTradingSupport.truncate(
                    "Out-of-order observation dropped (" + exchangeEventUtc
                        + " < " + persistedLastExchangeUtc + ").",
                    500
                ));
                PaperMarketDataHealthEntity saved = healthRepository.saveAndFlush(entity);
                return toItem(saved, nowUtc, isRuntimeConfirmed(saved), coordAuthorized);
            }
            if (exchangeEventUtc.equals(persistedLastExchangeUtc)
                && equalsScaled(request.markPrice(), entity.getLatestMark())
                && equalsScaled(request.bidPrice(), entity.getLatestBid())
                && equalsScaled(request.askPrice(), entity.getLatestAsk())) {
                entity.setDuplicateCount(safeInt(entity.getDuplicateCount()) + 1);
                entity.setLastIngestedUtc(ingestedAt);
                PaperMarketDataHealthEntity saved = healthRepository.saveAndFlush(entity);
                return toItem(saved, nowUtc, isRuntimeConfirmed(saved), coordAuthorized);
            }
        }

        long ageSeconds = Duration.between(exchangeEventUtc, nowUtc).getSeconds();
        if (ageSeconds > staleThresholdSeconds) {
            clearRuntimeConfirmationAfterCommit(instrument.getId());
            entity.setHealthStatus(PaperFeedHealthStatus.STALE);
            entity.setMissingCount(safeInt(entity.getMissingCount()) + 1);
            entity.setLastExchangeEventUtc(exchangeEventUtc);
            entity.setLastIngestedUtc(ingestedAt);
            entity.setLastObservationDelayMs(delayMs);
            entity.setLatestBid(request.bidPrice());
            entity.setLatestAsk(request.askPrice());
            entity.setLatestMark(request.markPrice());
            entity.setLastErrorDetail(PaperTradingSupport.truncate(
                "Market observation age " + ageSeconds + "s exceeded stale threshold " + staleThresholdSeconds + "s.",
                500
            ));
            PaperMarketDataHealthEntity saved = healthRepository.saveAndFlush(entity);
            persistServiceHealth(canonicalSymbol, ServiceHealthStatus.DEGRADED, delayMs, saved.getLastErrorDetail(), nowUtc);
            return toItem(saved, nowUtc, false, coordAuthorized);
        }

        // Valid fresh non-duplicate, non-out-of-order observation: transition cleanly to HEALTHY
        // and confirm liveness for the current runtime process instance.
        boolean recoveredFromDegraded = (previousStatus != PaperFeedHealthStatus.HEALTHY
            && previousStatus != PaperFeedHealthStatus.UNKNOWN)
            || awaitingPostRestartConfirmation;
        entity.setHealthStatus(PaperFeedHealthStatus.HEALTHY);
        entity.setLastExchangeEventUtc(exchangeEventUtc);
        entity.setLastIngestedUtc(ingestedAt);
        entity.setLastObservationDelayMs(delayMs);
        entity.setLatestBid(request.bidPrice());
        entity.setLatestAsk(request.askPrice());
        entity.setLatestMark(request.markPrice());
        entity.setLastErrorDetail(null);
        if (recoveredFromDegraded) {
            entity.setLastRecoveredUtc(nowUtc);
        }

        PaperMarketDataHealthEntity saved = healthRepository.saveAndFlush(entity);
        boolean confirmedNow = false;
        if (coordAuthorized) {
            markRuntimeConfirmedAfterCommit(instrument.getId(), exchangeEventUtc, startEpoch);
            confirmedNow = true;
        }
        if (recoveredFromDegraded) {
            persistServiceHealth(canonicalSymbol, ServiceHealthStatus.UP, delayMs, null, nowUtc);
            if (actorUserId != null) {
                notificationService.emitOperationalAlert(
                    actorUserId,
                    "PAPER_MARKET_DATA_RECOVERED",
                    OperationalAlertSeverity.INFO,
                    "PAPER_MARKET_DATA_MONITOR",
                    "Paper Market Data Recovered: " + canonicalSymbol,
                    "Market observation stream for " + canonicalSymbol + " recovered cleanly to HEALTHY.",
                    Map.of("instrument", canonicalSymbol, "delayMs", delayMs, "markPrice", request.markPrice().toPlainString()),
                    "feed-recovered:" + canonicalSymbol + ":" + nowUtc.toEpochMilli(),
                    corrId,
                    null,
                    null,
                    null
                );
            }
            if (optionalPortfolio != null) {
                evidenceService.recordEvidence(
                    optionalPortfolio, null, null,
                    "MARKET_DATA_RECOVERED",
                    canonicalSymbol,
                    corrId,
                    Map.of(
                        "instrument", canonicalSymbol,
                        "previousStatus", previousStatus.name(),
                        "recoveredAtUtc", nowUtc.toString(),
                        "markPrice", request.markPrice().toPlainString()
                    ),
                    null
                );
            }
        }
        return toItem(saved, nowUtc, confirmedNow, coordAuthorized);
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAnyAuthority('PAPER_READ','SYSTEM_MONITOR_READ')")
    public MarketDataHealthSummaryResponse getHealthSummary() {
        Instant nowUtc = utcClock.instant();
        var coord = instanceCoordinator.inspectCoordinationStatus();
        Page<PaperMarketDataHealthEntity> page = healthRepository.findAllByOrderByInstrumentSymbolAsc(PageRequest.of(0, 50));
        Map<String, InstrumentFeedHealthItem> byCanonical = new LinkedHashMap<>();
        for (PaperMarketDataHealthEntity row : page.getContent()) {
            String key = toCanonicalSymbol(row.getInstrumentSymbol());
            byCanonical.put(key, toItem(row, nowUtc, isRuntimeConfirmed(row), coord.authorizedForEntries()));
        }

        List<InstrumentFeedHealthItem> ordered = new ArrayList<>();
        boolean anyUnsafe = !coord.authorizedForEntries();
        for (String base : CANONICAL_BASES) {
            InstrumentFeedHealthItem item = byCanonical.get(base);
            if (item == null) {
                item = new InstrumentFeedHealthItem(
                    base, PaperFeedHealthStatus.UNKNOWN, null, null, null,
                    null, null, null, 0, 0, 0, 0, 0, null, null,
                    "No persisted live/simulated market observation recorded yet.",
                    false, false
                );
            }
            if (!item.entryPermitted()) {
                anyUnsafe = true;
            }
            ordered.add(item);
        }

        String banner;
        if (!coord.authorizedForEntries() && coord.restrictionBanner() != null) {
            banner = coord.restrictionBanner();
        } else if (anyUnsafe) {
            banner = "MARKET DATA DEGRADED OR STALE: New paper entries blocked for affected instruments until valid recovery.";
        } else {
            banner = "Market data feed health checks active for BTC, ETH, and PAXG (threshold " + staleThresholdSeconds + "s"
                + (coord.singleInstanceActiveLeader() ? "; single-active-instance enforced" : "") + ").";
        }

        return new MarketDataHealthSummaryResponse(!anyUnsafe, staleThresholdSeconds, banner, nowUtc, ordered);
    }

    /**
     * Read-only fast precheck gate; {@link #assertHealthyForEntryAuthoritative(InstrumentEntity)} performs
     * the authoritative locked check inside entry order persistence.
     */
    @Transactional(readOnly = true)
    public void assertHealthyForEntry(InstrumentEntity instrument) {
        assertHealthyForEntryInternal(instrument, false);
    }

    /**
     * Authoritative locking fail-closed gate invoked inside the entry order persistence transaction
     * ({@code FOR UPDATE} leaf lock on {@code paper_market_data_health}) to serialize against concurrent
     * outage, invalidation, or stale observations.
     */
    @Transactional
    public void assertHealthyForEntryAuthoritative(InstrumentEntity instrument) {
        assertHealthyForEntryInternal(instrument, true);
    }

    private void assertHealthyForEntryInternal(InstrumentEntity instrument, boolean lockForUpdate) {
        instanceCoordinator.assertAuthorizedForPaperEntries();
        if (instrument == null) {
            throw new BusinessRuleViolationException(
                "MARKET_DATA_UNSAFE_FOR_ENTRY",
                "Market data health check failed closed: instrument is required."
            );
        }
        PaperTradingSupport.enforcePaperInstrument(instrument);
        Optional<PaperMarketDataHealthEntity> opt = lockForUpdate
            ? healthRepository.findByInstrumentIdForUpdate(instrument.getId())
            : healthRepository.findByInstrument_Id(instrument.getId());
        if (opt.isEmpty()) {
            throw new BusinessRuleViolationException(
                "MARKET_DATA_UNSAFE_FOR_ENTRY",
                "Market data health check failed closed for " + instrument.getSymbol()
                    + " (status=UNKNOWN, no valid market observation recorded)."
            );
        }
        PaperMarketDataHealthEntity health = opt.get();
        Instant nowUtc = utcClock.instant();
        boolean staleByClock = health.getLastExchangeEventUtc() == null
            || Duration.between(health.getLastExchangeEventUtc(), nowUtc).getSeconds() > staleThresholdSeconds;
        boolean runtimeConfirmed = isRuntimeConfirmed(health);
        if (health.getHealthStatus() != PaperFeedHealthStatus.HEALTHY || staleByClock || !runtimeConfirmed) {
            throw new BusinessRuleViolationException(
                "MARKET_DATA_UNSAFE_FOR_ENTRY",
                "Market data health check failed closed for " + instrument.getSymbol()
                    + " (status=" + health.getHealthStatus()
                    + ", staleByClock=" + staleByClock
                    + ", postRestartConfirmed=" + runtimeConfirmed + ")."
            );
        }
    }

    @Transactional(readOnly = true)
    public Optional<BigDecimal> findLatestValidMarkPrice(Long instrumentId) {
        return healthRepository.findByInstrument_Id(instrumentId)
            .filter(h -> h.getHealthStatus() == PaperFeedHealthStatus.HEALTHY && h.getLatestMark() != null)
            .map(PaperMarketDataHealthEntity::getLatestMark);
    }

    private void emitFeedOutageAlertAndEvidence(
        PortfolioEntity optionalPortfolio,
        Long actorUserId,
        String canonicalSymbol,
        PaperMarketDataHealthEntity saved,
        String corrId
    ) {
        if (actorUserId != null) {
            OperationalAlertSeverity severity = saved.getHealthStatus() == PaperFeedHealthStatus.OUTAGE
                ? OperationalAlertSeverity.CRITICAL
                : OperationalAlertSeverity.HIGH;
            notificationService.emitOperationalAlert(
                actorUserId,
                "PAPER_MARKET_DATA_OUTAGE",
                severity,
                "PAPER_MARKET_DATA_MONITOR",
                "Market Data Alert (" + saved.getHealthStatus() + "): " + canonicalSymbol,
                saved.getLastErrorDetail(),
                Map.of(
                    "instrument", canonicalSymbol,
                    "healthStatus", saved.getHealthStatus().name(),
                    "outageCount", saved.getOutageCount(),
                    "invalidCount", saved.getInvalidCount()
                ),
                "feed-alert:" + canonicalSymbol + ":" + saved.getHealthStatus() + ":" + saved.getUpdatedAtUtc().toEpochMilli(),
                corrId,
                null,
                null,
                null
            );
        }
        if (optionalPortfolio != null) {
            evidenceService.recordEvidence(
                optionalPortfolio, null, null,
                "MARKET_DATA_" + saved.getHealthStatus().name(),
                canonicalSymbol,
                corrId,
                Map.of(
                    "instrument", canonicalSymbol,
                    "healthStatus", saved.getHealthStatus().name(),
                    "detail", saved.getLastErrorDetail() != null ? saved.getLastErrorDetail() : ""
                ),
                null
            );
        }
    }

    private InstrumentEntity resolveApprovedInstrument(String rawSymbol) {
        if (rawSymbol == null || rawSymbol.isBlank()) {
            throw new BusinessRuleViolationException("UNSUPPORTED_PAPER_INSTRUMENT", "Instrument symbol is required.");
        }
        String sym = rawSymbol.trim().toUpperCase(Locale.ROOT);
        String canonical = EXACT_CANONICAL_MAP.get(sym);
        if (canonical == null) {
            throw new BusinessRuleViolationException(
                "UNSUPPORTED_PAPER_INSTRUMENT",
                "Unsupported market-data symbol '" + rawSymbol + "'. Allowed: BTCUSD, ETHUSD, PAXGUSD."
            );
        }
        Optional<InstrumentEntity> exact = instrumentRepository.findBySymbol(sym);
        if (exact.isPresent()) {
            return exact.get();
        }
        for (String candidate : List.of(canonical + "USD", canonical)) {
            Optional<InstrumentEntity> found = instrumentRepository.findBySymbol(candidate);
            if (found.isPresent()) {
                return found.get();
            }
        }
        throw new BusinessRuleViolationException(
            "UNSUPPORTED_PAPER_INSTRUMENT",
            "No supported BTCUSD, ETHUSD, or PAXGUSD instrument found for symbol '" + rawSymbol + "'."
        );
    }

    private PaperMarketDataHealthEntity createNewHealthRow(InstrumentEntity instrument, String canonicalSymbol) {
        PaperMarketDataHealthEntity entity = new PaperMarketDataHealthEntity();
        entity.setExternalUuid(UuidV7Generator.generate());
        entity.setInstrument(instrument);
        entity.setInstrumentSymbol(canonicalSymbol);
        entity.setHealthStatus(PaperFeedHealthStatus.UNKNOWN);
        return entity;
    }

    private void persistServiceHealth(
        String canonicalSymbol,
        ServiceHealthStatus status,
        long delayMs,
        String message,
        Instant checkedAt
    ) {
        ServiceHealthEventEntity event = new ServiceHealthEventEntity();
        event.setComponentName("PAPER_FEED_" + canonicalSymbol);
        event.setHealthStatus(status);
        event.setLatencyMs((int) Math.max(0L, Math.min(Integer.MAX_VALUE, delayMs)));
        event.setErrorMessage(PaperTradingSupport.truncate(message, 255));
        event.setCheckedAtUtc(checkedAt);
        serviceHealthEventRepository.save(event);
    }

    private InstrumentFeedHealthItem toItem(
        PaperMarketDataHealthEntity e,
        Instant nowUtc,
        boolean runtimeConfirmed,
        boolean coordinatorAuthorized
    ) {
        boolean stale = e.getHealthStatus() == PaperFeedHealthStatus.STALE
            || (e.getLastExchangeEventUtc() != null
                && Duration.between(e.getLastExchangeEventUtc(), nowUtc).getSeconds() > staleThresholdSeconds
                && e.getHealthStatus() != PaperFeedHealthStatus.UNKNOWN);
        boolean awaitingRestartRecovery = e.getHealthStatus() == PaperFeedHealthStatus.HEALTHY
            && !stale
            && !runtimeConfirmed;
        PaperFeedHealthStatus effectiveStatus;
        if (stale && e.getHealthStatus() == PaperFeedHealthStatus.HEALTHY) {
            effectiveStatus = PaperFeedHealthStatus.STALE;
        } else if (awaitingRestartRecovery) {
            effectiveStatus = PaperFeedHealthStatus.UNKNOWN;
        } else {
            effectiveStatus = e.getHealthStatus();
        }
        boolean entryPermitted = coordinatorAuthorized
            && effectiveStatus == PaperFeedHealthStatus.HEALTHY
            && !stale
            && runtimeConfirmed;
        String detail = awaitingRestartRecovery
            ? "Persisted HEALTHY state awaiting fresh post-restart market observation before allowing entries."
            : e.getLastErrorDetail();
        return new InstrumentFeedHealthItem(
            toCanonicalSymbol(e.getInstrumentSymbol()),
            effectiveStatus,
            e.getLastExchangeEventUtc(),
            e.getLastIngestedUtc(),
            e.getLastObservationDelayMs(),
            e.getLatestBid(),
            e.getLatestAsk(),
            e.getLatestMark(),
            safeInt(e.getMissingCount()),
            safeInt(e.getDuplicateCount()),
            safeInt(e.getInvalidCount()),
            safeInt(e.getOutOfOrderCount()),
            safeInt(e.getOutageCount()),
            e.getLastOutageUtc(),
            e.getLastRecoveredUtc(),
            detail,
            stale,
            entryPermitted
        );
    }

    private boolean isRuntimeConfirmed(PaperMarketDataHealthEntity health) {
        if (health == null || health.getInstrument() == null || health.getLastExchangeEventUtc() == null) {
            return false;
        }
        Instant confirmedTs = runtimeConfirmedExchangeTsByInstrumentId.get(health.getInstrument().getId());
        if (confirmedTs == null) {
            return false;
        }
        return !confirmedTs.truncatedTo(ChronoUnit.MICROS)
            .isBefore(health.getLastExchangeEventUtc().truncatedTo(ChronoUnit.MICROS));
    }

    private void markRuntimeConfirmedAfterCommit(Long instrumentId, Instant exchangeTimestampUtc, long expectedEpoch) {
        if (instrumentId == null || exchangeTimestampUtc == null) {
            return;
        }
        Runnable applyConfirmation = () -> {
            if (instanceCoordinator.isAuthorizedAndUnchangedEpoch(expectedEpoch)) {
                runtimeConfirmedExchangeTsByInstrumentId.put(instrumentId, exchangeTimestampUtc);
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    applyConfirmation.run();
                }
            });
        } else {
            applyConfirmation.run();
        }
    }

    private void clearRuntimeConfirmationAfterCommit(Long instrumentId) {
        if (instrumentId == null) {
            return;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    runtimeConfirmedExchangeTsByInstrumentId.remove(instrumentId);
                }
            });
        } else {
            runtimeConfirmedExchangeTsByInstrumentId.remove(instrumentId);
        }
    }

    private static String toCanonicalSymbol(String sym) {
        if (sym == null) {
            return "";
        }
        String u = sym.trim().toUpperCase(Locale.ROOT);
        return EXACT_CANONICAL_MAP.getOrDefault(u, u);
    }

    private static boolean equalsScaled(BigDecimal a, BigDecimal b) {
        return a != null && b != null && a.compareTo(b) == 0;
    }

    private static int safeInt(Integer v) {
        return v == null ? 0 : v;
    }
}
