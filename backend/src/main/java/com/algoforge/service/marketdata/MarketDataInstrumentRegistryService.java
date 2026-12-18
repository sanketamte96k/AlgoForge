package com.algoforge.service.marketdata;

import com.algoforge.common.exception.MarketDataUnavailableException;
import com.algoforge.common.exception.ResourceNotFoundException;
import com.algoforge.config.MarketDataProperties;
import com.algoforge.entity.ExchangeConnectionEventEntity;
import com.algoforge.entity.ExchangeContractSpecEntity;
import com.algoforge.entity.ExchangeEntity;
import com.algoforge.entity.InstrumentEntity;
import com.algoforge.enums.ExchangeChannelConnectionState;
import com.algoforge.enums.ExchangeChannelType;
import com.algoforge.enums.MarketDataChannelType;
import com.algoforge.enums.MarketDataStreamStatus;
import com.algoforge.repository.ExchangeConnectionEventRepository;
import com.algoforge.repository.ExchangeContractSpecRepository;
import com.algoforge.repository.ExchangeRepository;
import com.algoforge.repository.MarketDataStreamStateRepository;
import com.algoforge.service.marketdata.MarketDataInstrumentCatalog.ApprovedInstrumentSpec;
import com.algoforge.service.marketdata.delta.DeltaIndiaApiDtos.DeltaProductSnapshot;
import com.algoforge.service.marketdata.delta.DeltaIndiaPublicRestClient;
import com.algoforge.service.marketdata.dto.MarketDataDtos.MarketDataInstrumentSyncItem;
import com.algoforge.service.marketdata.dto.MarketDataDtos.MarketDataSyncResponse;
import com.algoforge.service.marketdata.dto.MarketDataDtos.MarketInstrumentResponse;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Manages the verified read-only market-data instrument registry for {@code BTC}, {@code ETH}, and
 * {@code PAXG} on Delta Exchange India. Never activates live trading execution and never overwrites
 * verified contract metadata with incomplete upstream payloads.
 */
@Service
public class MarketDataInstrumentRegistryService {

    private static final int MAX_ERROR_DETAIL_LEN = 250;

    private final MarketDataProperties properties;
    private final DeltaIndiaPublicRestClient deltaRestClient;
    private final ExchangeRepository exchangeRepository;
    private final ExchangeContractSpecRepository contractSpecRepository;
    private final MarketDataStreamStateRepository streamStateRepository;
    private final ExchangeConnectionEventRepository connectionEventRepository;
    private final TransactionTemplate transactionTemplate;

    public MarketDataInstrumentRegistryService(
        MarketDataProperties properties,
        DeltaIndiaPublicRestClient deltaRestClient,
        ExchangeRepository exchangeRepository,
        ExchangeContractSpecRepository contractSpecRepository,
        MarketDataStreamStateRepository streamStateRepository,
        ExchangeConnectionEventRepository connectionEventRepository,
        TransactionTemplate transactionTemplate
    ) {
        this.properties = Objects.requireNonNull(properties);
        this.deltaRestClient = Objects.requireNonNull(deltaRestClient);
        this.exchangeRepository = Objects.requireNonNull(exchangeRepository);
        this.contractSpecRepository = Objects.requireNonNull(contractSpecRepository);
        this.streamStateRepository = Objects.requireNonNull(streamStateRepository);
        this.connectionEventRepository = Objects.requireNonNull(connectionEventRepository);
        this.transactionTemplate = Objects.requireNonNull(transactionTemplate);
    }

    @Transactional(readOnly = true)
    public List<MarketInstrumentResponse> getSupportedInstruments() {
        List<ExchangeContractSpecEntity> specs = contractSpecRepository.findActiveSpecsForExchangeAndSymbols(
            MarketDataInstrumentCatalog.EXCHANGE_CODE_DELTA_INDIA,
            MarketDataInstrumentCatalog.approvedCanonicalSymbols()
        );
        Map<String, ExchangeContractSpecEntity> byCanonical = deduplicateByCanonicalSymbol(specs);
        List<MarketInstrumentResponse> responses = new ArrayList<>(MarketDataInstrumentCatalog.allApproved().size());
        for (ApprovedInstrumentSpec approved : MarketDataInstrumentCatalog.allApproved()) {
            ExchangeContractSpecEntity spec = byCanonical.get(approved.canonicalSymbol());
            if (spec != null) {
                responses.add(toInstrumentResponse(spec));
            }
        }
        return List.copyOf(responses);
    }

    @Transactional(readOnly = true)
    public MarketInstrumentResponse getSupportedInstrument(String rawSymbol) {
        ApprovedInstrumentSpec approved = MarketDataInstrumentCatalog.requireApprovedSymbol(rawSymbol);
        List<ExchangeContractSpecEntity> specs = contractSpecRepository.findActiveSpecsForExchangeAndSymbol(
            MarketDataInstrumentCatalog.EXCHANGE_CODE_DELTA_INDIA,
            approved.canonicalSymbol()
        );
        if (specs.isEmpty()) {
            throw new ResourceNotFoundException(
                "INSTRUMENT_SPEC_NOT_FOUND",
                "Active Delta Exchange India contract specification not found for " + approved.canonicalSymbol() + "."
            );
        }
        return toInstrumentResponse(specs.getFirst());
    }

    /**
     * Synchronizes approved instrument metadata ({@code BTC}, {@code ETH}, {@code PAXG}) from Delta
     * Exchange India {@code GET /v2/products} without holding database transactions open during
     * remote HTTP calls. Repeatable and idempotent.
     */
    public MarketDataSyncResponse syncAllInstruments() {
        if (!properties.getDeltaIndia().isEnabled()) {
            throw new MarketDataUnavailableException(
                "MARKET_DATA_DISABLED",
                "Delta Exchange India read-only market-data integration is currently disabled."
            );
        }

        final List<DeltaProductSnapshot> fetchedProducts;
        try {
            fetchedProducts = deltaRestClient.fetchApprovedProducts();
        } catch (MarketDataUnavailableException ex) {
            recordRestSyncFailure(ex.getErrorCode(), ex.getMessage());
            throw ex;
        }

        Instant syncedAt = Instant.now();
        return transactionTemplate.execute(status -> applySyncedProducts(fetchedProducts, syncedAt));
    }

    private MarketDataSyncResponse applySyncedProducts(
        List<DeltaProductSnapshot> fetchedProducts,
        Instant syncedAt
    ) {
        ExchangeEntity deltaExchange = exchangeRepository.findByExchangeCode(
            MarketDataInstrumentCatalog.EXCHANGE_CODE_DELTA_INDIA
        ).orElseThrow(() -> new ResourceNotFoundException(
            "EXCHANGE_NOT_FOUND",
            "DELTA_INDIA exchange registry entry is missing."
        ));

        Map<Long, DeltaProductSnapshot> productById = new HashMap<>();
        for (DeltaProductSnapshot product : fetchedProducts) {
            productById.put(product.productId(), product);
        }

        List<ExchangeContractSpecEntity> specs = contractSpecRepository.findActiveSpecsForExchangeAndSymbols(
            MarketDataInstrumentCatalog.EXCHANGE_CODE_DELTA_INDIA,
            MarketDataInstrumentCatalog.approvedCanonicalSymbols()
        );
        Map<String, ExchangeContractSpecEntity> specByCanonical = deduplicateByCanonicalSymbol(specs);
        Map<String, com.algoforge.entity.MarketDataStreamStateEntity> streamByCanonical = new HashMap<>();
        for (var stream : streamStateRepository.findByExchangeCodeAndChannelType(
            MarketDataInstrumentCatalog.EXCHANGE_CODE_DELTA_INDIA,
            MarketDataChannelType.REST
        )) {
            if (MarketDataInstrumentCatalog.CHANNEL_SCOPE_ALL.equals(stream.getTimeframeCode())) {
                streamByCanonical.putIfAbsent(stream.getInstrument().getSymbol(), stream);
            }
        }

        List<MarketDataInstrumentSyncItem> items = new ArrayList<>();
        int verifiedCount = 0;
        int degradedCount = 0;

        for (ApprovedInstrumentSpec approved : MarketDataInstrumentCatalog.allApproved()) {
            ExchangeContractSpecEntity spec = specByCanonical.get(approved.canonicalSymbol());
            if (spec == null) {
                degradedCount++;
                items.add(new MarketDataInstrumentSyncItem(
                    approved.canonicalSymbol(),
                    approved.exchangeSymbol(),
                    approved.deltaProductId(),
                    false,
                    false,
                    null,
                    null,
                    MarketDataStreamStatus.DEGRADED,
                    "Missing local active contract specification row."
                ));
                continue;
            }

            DeltaProductSnapshot remote = productById.get(approved.deltaProductId());
            var stream = getOrCreateRestStreamState(deltaExchange, spec.getInstrument(), streamByCanonical);

            if (remote == null || !isCompatibleProduct(approved, remote)) {
                spec.setSpecVerified(Boolean.FALSE);
                spec.setLastSyncedAtUtc(syncedAt);
                contractSpecRepository.save(spec);

                String detail = remote == null
                    ? "Delta /v2/products omitted expected product ID " + approved.deltaProductId() + "."
                    : "Delta product metadata mismatch for " + approved.exchangeSymbol() + ".";
                stream.setStreamStatus(MarketDataStreamStatus.DEGRADED);
                stream.setConsecutiveFailures(stream.getConsecutiveFailures() + 1);
                stream.setLastErrorDetail(truncateDetail(detail));
                streamStateRepository.save(stream);

                degradedCount++;
                items.add(new MarketDataInstrumentSyncItem(
                    approved.canonicalSymbol(),
                    approved.exchangeSymbol(),
                    approved.deltaProductId(),
                    false,
                    false,
                    remote != null ? remote.state() : spec.getProductState(),
                    remote != null ? remote.tradingStatus() : spec.getTradingStatus(),
                    MarketDataStreamStatus.DEGRADED,
                    detail
                ));
                continue;
            }

            boolean operational = "live".equalsIgnoreCase(remote.state())
                && "operational".equalsIgnoreCase(remote.tradingStatus());

            spec.setExchangeProductId(remote.productId());
            spec.setTickSize(remote.tickSize());
            spec.setContractMultiplier(remote.contractValue());
            spec.setProductState(remote.state());
            spec.setTradingStatus(remote.tradingStatus());
            spec.setSpecVerified(operational);
            spec.setLastSyncedAtUtc(syncedAt);
            contractSpecRepository.save(spec);

            if (operational) {
                stream.setStreamStatus(MarketDataStreamStatus.CONNECTED);
                stream.setLastIngestedUtc(syncedAt);
                stream.setConsecutiveFailures(0);
                stream.setLastErrorDetail(null);
                verifiedCount++;
            } else {
                stream.setStreamStatus(MarketDataStreamStatus.DEGRADED);
                stream.setLastIngestedUtc(syncedAt);
                stream.setConsecutiveFailures(stream.getConsecutiveFailures() + 1);
                stream.setLastErrorDetail(truncateDetail(
                    "Exchange product not operational (state=" + remote.state()
                        + ", trading_status=" + remote.tradingStatus() + ")"
                ));
                degradedCount++;
            }
            streamStateRepository.save(stream);

            items.add(new MarketDataInstrumentSyncItem(
                approved.canonicalSymbol(),
                approved.exchangeSymbol(),
                approved.deltaProductId(),
                true,
                operational,
                remote.state(),
                remote.tradingStatus(),
                stream.getStreamStatus(),
                operational ? "Verified against Delta Exchange India /v2/products." : stream.getLastErrorDetail()
            ));
        }

        recordConnectionEvent(
            deltaExchange,
            degradedCount == 0 ? ExchangeChannelConnectionState.CONNECTED : ExchangeChannelConnectionState.DEGRADED,
            "Read-only Delta India /v2/products sync completed: verified=" + verifiedCount + ", degraded=" + degradedCount,
            syncedAt
        );

        return new MarketDataSyncResponse(
            true,
            syncedAt,
            verifiedCount,
            degradedCount,
            List.copyOf(items)
        );
    }

    private void recordRestSyncFailure(String errorCode, String message) {
        transactionTemplate.executeWithoutResult(status -> {
            ExchangeEntity deltaExchange = exchangeRepository.findByExchangeCode(
                MarketDataInstrumentCatalog.EXCHANGE_CODE_DELTA_INDIA
            ).orElse(null);
            if (deltaExchange == null) {
                return;
            }
            boolean rateLimited = "MARKET_DATA_RATE_LIMITED".equals(errorCode);
            MarketDataStreamStatus streamStatus = rateLimited
                ? MarketDataStreamStatus.RATE_LIMITED
                : MarketDataStreamStatus.DEGRADED;
            ExchangeChannelConnectionState connState = rateLimited
                ? ExchangeChannelConnectionState.RATE_LIMITED
                : ExchangeChannelConnectionState.DEGRADED;

            for (var stream : streamStateRepository.findByExchangeCodeAndChannelType(
                MarketDataInstrumentCatalog.EXCHANGE_CODE_DELTA_INDIA,
                MarketDataChannelType.REST
            )) {
                if (MarketDataInstrumentCatalog.CHANNEL_SCOPE_ALL.equals(stream.getTimeframeCode())) {
                    stream.setStreamStatus(streamStatus);
                    stream.setConsecutiveFailures(stream.getConsecutiveFailures() + 1);
                    stream.setLastErrorDetail(truncateDetail(message));
                    streamStateRepository.save(stream);
                }
            }
            recordConnectionEvent(
                deltaExchange,
                connState,
                "Read-only Delta India /v2/products sync failed [" + errorCode + "]: " + message,
                Instant.now()
            );
        });
    }

    private com.algoforge.entity.MarketDataStreamStateEntity getOrCreateRestStreamState(
        ExchangeEntity exchange,
        InstrumentEntity instrument,
        Map<String, com.algoforge.entity.MarketDataStreamStateEntity> cache
    ) {
        var existing = cache.get(instrument.getSymbol());
        if (existing != null) {
            return existing;
        }
        var created = new com.algoforge.entity.MarketDataStreamStateEntity();
        created.setExchange(exchange);
        created.setInstrument(instrument);
        created.setChannelType(MarketDataChannelType.REST);
        created.setTimeframeCode(MarketDataInstrumentCatalog.CHANNEL_SCOPE_ALL);
        created.setStreamStatus(MarketDataStreamStatus.DISCONNECTED);
        created.setConsecutiveFailures(0);
        return created;
    }

    private void recordConnectionEvent(
        ExchangeEntity exchange,
        ExchangeChannelConnectionState state,
        String reasonDetail,
        Instant occurredAtUtc
    ) {
        ExchangeConnectionEventEntity event = new ExchangeConnectionEventEntity();
        event.setExchange(exchange);
        event.setChannelType(ExchangeChannelType.REST);
        event.setConnectionState(state);
        event.setReasonDetail(truncateDetail(reasonDetail));
        event.setOccurredAtUtc(occurredAtUtc);
        connectionEventRepository.save(event);
    }

    private static boolean isCompatibleProduct(ApprovedInstrumentSpec expected, DeltaProductSnapshot remote) {
        return remote.productId() == expected.deltaProductId()
            && expected.exchangeSymbol().equalsIgnoreCase(remote.exchangeSymbol())
            && "perpetual_futures".equalsIgnoreCase(remote.contractType())
            && expected.quoteCurrency().equalsIgnoreCase(remote.quotingCurrency())
            && expected.settlementCurrency().equalsIgnoreCase(remote.settlingCurrency());
    }

    private static Map<String, ExchangeContractSpecEntity> deduplicateByCanonicalSymbol(
        List<ExchangeContractSpecEntity> specs
    ) {
        Map<String, ExchangeContractSpecEntity> map = new HashMap<>();
        for (ExchangeContractSpecEntity spec : specs) {
            map.putIfAbsent(spec.getInstrument().getSymbol(), spec);
        }
        return map;
    }

    private static MarketInstrumentResponse toInstrumentResponse(ExchangeContractSpecEntity spec) {
        return new MarketInstrumentResponse(
            spec.getInstrument().getExternalUuid(),
            spec.getInstrument().getSymbol(),
            spec.getInstrument().getAssetName(),
            spec.getInstrument().getAssetClass(),
            spec.getExchange().getExchangeCode(),
            spec.getExchangeSymbol(),
            spec.getExchangeProductId(),
            spec.getContractType(),
            spec.getQuoteCurrency(),
            spec.getSettlementCurrency(),
            spec.getTickSize(),
            spec.getContractMultiplier(),
            spec.getLotSize(),
            spec.getMinOrderQty(),
            spec.getMaxExchangeLeverage(),
            spec.getProductState(),
            spec.getTradingStatus(),
            spec.getSpecVerified(),
            spec.getLastSyncedAtUtc(),
            spec.getExchange().getIsActive()
        );
    }

    private static String truncateDetail(String value) {
        if (value == null || value.isBlank()) {
            return "Unknown upstream market-data error.";
        }
        String trimmed = value.trim();
        return trimmed.length() <= MAX_ERROR_DETAIL_LEN ? trimmed : trimmed.substring(0, MAX_ERROR_DETAIL_LEN);
    }
}
