package com.algoforge.service.marketdata;

import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.enums.AssetClass;
import com.algoforge.enums.StrategyTimeframe;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Authoritative compile-time allow-list of supported instruments and verified Delta Exchange India
 * contract identities for Phase 16.4.3.2. Strictly rejects unsupported symbols so arbitrary user
 * parameters never reach outbound exchange REST requests.
 */
public final class MarketDataInstrumentCatalog {

    public static final String EXCHANGE_CODE_DELTA_INDIA = "DELTA_INDIA";
    public static final String DATA_SOURCE_DELTA_INDIA_REST = "DELTA_INDIA_REST";
    public static final String CHANNEL_SCOPE_ALL = "ALL";

    public record ApprovedInstrumentSpec(
        String canonicalSymbol,
        String exchangeSymbol,
        long deltaProductId,
        AssetClass assetClass,
        String quoteCurrency,
        String settlementCurrency
    ) {
    }

    private static final List<ApprovedInstrumentSpec> APPROVED = List.of(
        new ApprovedInstrumentSpec("BTC", "BTCUSD", 27L, AssetClass.CRYPTO, "USD", "USD"),
        new ApprovedInstrumentSpec("ETH", "ETHUSD", 3136L, AssetClass.CRYPTO, "USD", "USD"),
        new ApprovedInstrumentSpec("PAXG", "PAXGUSD", 123006L, AssetClass.COMMODITY_TOKEN, "USD", "USD")
    );

    private static final Map<String, ApprovedInstrumentSpec> BY_CANONICAL = Map.of(
        "BTC", APPROVED.get(0),
        "ETH", APPROVED.get(1),
        "PAXG", APPROVED.get(2)
    );

    private static final Map<String, ApprovedInstrumentSpec> BY_EXCHANGE_SYMBOL = Map.of(
        "BTCUSD", APPROVED.get(0),
        "ETHUSD", APPROVED.get(1),
        "PAXGUSD", APPROVED.get(2)
    );

    private static final Map<Long, ApprovedInstrumentSpec> BY_PRODUCT_ID = Map.of(
        27L, APPROVED.get(0),
        3136L, APPROVED.get(1),
        123006L, APPROVED.get(2)
    );

    private MarketDataInstrumentCatalog() {
    }

    public static List<ApprovedInstrumentSpec> allApproved() {
        return APPROVED;
    }

    public static List<String> approvedCanonicalSymbols() {
        return List.of("BTC", "ETH", "PAXG");
    }

    public static ApprovedInstrumentSpec requireApprovedSymbol(String rawSymbol) {
        if (rawSymbol == null || rawSymbol.isBlank()) {
            throw new BusinessRuleViolationException(
                "UNSUPPORTED_INSTRUMENT",
                "Instrument symbol is required and must be one of BTC, ETH, PAXG."
            );
        }
        String normalized = rawSymbol.trim().toUpperCase(Locale.ROOT);
        ApprovedInstrumentSpec spec = BY_CANONICAL.get(normalized);
        if (spec == null) {
            throw new BusinessRuleViolationException(
                "UNSUPPORTED_INSTRUMENT",
                "Unsupported instrument symbol '" + normalized + "'. Only BTC, ETH, and PAXG are permitted."
            );
        }
        return spec;
    }

    public static Optional<ApprovedInstrumentSpec> findByExchangeSymbol(String exchangeSymbol) {
        if (exchangeSymbol == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(BY_EXCHANGE_SYMBOL.get(exchangeSymbol.trim().toUpperCase(Locale.ROOT)));
    }

    public static Optional<ApprovedInstrumentSpec> findByDeltaProductId(long productId) {
        return Optional.ofNullable(BY_PRODUCT_ID.get(productId));
    }

    public static long durationSeconds(StrategyTimeframe timeframe) {
        return switch (timeframe) {
            case M1 -> 60L;
            case M5 -> 300L;
            case M15 -> 900L;
            case M30 -> 1800L;
            case H1 -> 3600L;
            case H4 -> 14400L;
            case D1 -> 86400L;
        };
    }
}
