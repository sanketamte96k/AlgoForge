package com.algoforge.service.risk;

import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.entity.ExchangeContractSpecEntity;
import com.algoforge.entity.InstrumentEntity;
import com.algoforge.service.marketdata.MarketDataInstrumentCatalog;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Locale;

/**
 * Authoritative contract metadata and exact {@link BigDecimal} tick/lot/minimum-quantity validator
 * shared across risk reservation evaluation and paper execution boundaries.
 */
public final class ContractSpecificationValidator {

    private static final int MAX_PRICE_SCALE = 8;
    private static final int MAX_QTY_SCALE = 12;

    private ContractSpecificationValidator() {
    }

    /**
     * Validates that {@code spec} has complete, active, operational, non-null Delta Exchange India
     * metadata parity for the supplied {@code instrument} and {@code portfolioReportingCurrency}.
     */
    public static void validateAuthoritativeMetadata(
        ExchangeContractSpecEntity spec,
        InstrumentEntity instrument,
        String portfolioReportingCurrency,
        Instant nowUtc
    ) {
        if (spec == null) {
            throw new BusinessRuleViolationException(
                "CONTRACT_SPEC_UNVERIFIED",
                "Contract specification is required for entry validation."
            );
        }
        if (instrument == null || spec.getInstrument() == null
            || !spec.getInstrument().getId().equals(instrument.getId())) {
            throw new BusinessRuleViolationException(
                "CONTRACT_SPEC_INSTRUMENT_MISMATCH",
                "Contract spec does not match requested instrument."
            );
        }
        if (spec.getExchangeSymbol() == null || spec.getExchangeSymbol().isBlank()) {
            throw new BusinessRuleViolationException(
                "CONTRACT_SPEC_METADATA_INCOMPLETE",
                "Contract spec exchangeSymbol is required."
            );
        }
        MarketDataInstrumentCatalog.ApprovedInstrumentSpec approvedSpec =
            MarketDataInstrumentCatalog.findByExchangeSymbol(spec.getExchangeSymbol())
                .orElseThrow(() -> new BusinessRuleViolationException(
                    "UNSUPPORTED_CONTRACT_SYMBOL",
                    "Contract spec exchange symbol '" + spec.getExchangeSymbol()
                        + "' is outside the approved Delta India contract registry (BTCUSD, ETHUSD, PAXGUSD)."
                ));
        String canonicalInstrument = toCanonicalApprovedSymbol(instrument.getSymbol());
        if (canonicalInstrument == null || !approvedSpec.canonicalSymbol().equalsIgnoreCase(canonicalInstrument)) {
            throw new BusinessRuleViolationException(
                "CONTRACT_SPEC_SYMBOL_MISMATCH",
                "Contract spec exchange symbol '" + spec.getExchangeSymbol()
                    + "' does not refer to approved instrument '" + instrument.getSymbol() + "'."
            );
        }
        if (spec.getExchangeProductId() == null) {
            throw new BusinessRuleViolationException(
                "CONTRACT_SPEC_METADATA_INCOMPLETE",
                "Contract spec exchangeProductId is required and cannot be null."
            );
        }
        if (spec.getExchangeProductId().longValue() != approvedSpec.deltaProductId()) {
            throw new BusinessRuleViolationException(
                "CONTRACT_SPEC_PRODUCT_ID_MISMATCH",
                "Contract spec exchangeProductId " + spec.getExchangeProductId()
                    + " does not match Delta registry product ID " + approvedSpec.deltaProductId()
                    + " for " + approvedSpec.exchangeSymbol() + "."
            );
        }
        if (spec.getProductState() == null || spec.getProductState().isBlank()) {
            throw new BusinessRuleViolationException(
                "CONTRACT_SPEC_METADATA_INCOMPLETE",
                "Contract spec productState is required and cannot be null."
            );
        }
        if (!"live".equalsIgnoreCase(spec.getProductState().trim())) {
            throw new BusinessRuleViolationException(
                "CONTRACT_SPEC_INACTIVE",
                "Contract spec is inactive (productState=" + spec.getProductState() + ")."
            );
        }
        if (spec.getTradingStatus() == null || spec.getTradingStatus().isBlank()) {
            throw new BusinessRuleViolationException(
                "CONTRACT_SPEC_METADATA_INCOMPLETE",
                "Contract spec tradingStatus is required and cannot be null."
            );
        }
        if (!"operational".equalsIgnoreCase(spec.getTradingStatus().trim())) {
            throw new BusinessRuleViolationException(
                "CONTRACT_SPEC_INACTIVE",
                "Contract spec is non-operational (tradingStatus=" + spec.getTradingStatus() + ")."
            );
        }
        if (spec.getEffectiveFromUtc() == null) {
            throw new BusinessRuleViolationException(
                "CONTRACT_SPEC_METADATA_INCOMPLETE",
                "Contract spec effectiveFromUtc is required."
            );
        }
        if (spec.getEffectiveFromUtc().isAfter(nowUtc)) {
            throw new BusinessRuleViolationException(
                "CONTRACT_SPEC_INACTIVE",
                "Contract spec is not yet effective for active risk evaluation."
            );
        }
        if (spec.getEffectiveToUtc() != null) {
            throw new BusinessRuleViolationException(
                "CONTRACT_SPEC_EXPIRED",
                "Contract spec is expired and cannot be used for active risk evaluation."
            );
        }
        if (spec.getContractMultiplier() == null || spec.getContractMultiplier().compareTo(BigDecimal.ZERO) <= 0
            || spec.getTickSize() == null || spec.getTickSize().compareTo(BigDecimal.ZERO) <= 0
            || spec.getLotSize() == null || spec.getLotSize().compareTo(BigDecimal.ZERO) <= 0
            || spec.getMinOrderQty() == null || spec.getMinOrderQty().compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessRuleViolationException(
                "CONTRACT_SPEC_METADATA_INCOMPLETE",
                "Contract spec multiplier, tickSize, lotSize, and minOrderQty must be strictly positive and non-null."
            );
        }
        if (spec.getSettlementCurrency() == null || spec.getSettlementCurrency().isBlank()
            || portfolioReportingCurrency == null
            || !portfolioReportingCurrency.equalsIgnoreCase(spec.getSettlementCurrency().trim())) {
            throw new BusinessRuleViolationException(
                "SETTLEMENT_CURRENCY_MISMATCH",
                "Contract spec settlement currency " + spec.getSettlementCurrency()
                    + " does not match portfolio currency " + portfolioReportingCurrency + "."
            );
        }
    }

    /**
     * Validates order prices and quantity strictly against contract tickSize, lotSize,
     * minOrderQty, and maximum storage scales using exact {@link BigDecimal} arithmetic with zero
     * silent rounding.
     */
    public static void validateOrderPrecision(
        ExchangeContractSpecEntity spec,
        BigDecimal price,
        BigDecimal stopLossPrice,
        BigDecimal quantity,
        boolean requirePositiveStopLoss
    ) {
        if (spec == null || spec.getTickSize() == null || spec.getLotSize() == null || spec.getMinOrderQty() == null) {
            throw new BusinessRuleViolationException(
                "CONTRACT_SPEC_METADATA_INCOMPLETE",
                "Authoritative contract specification precision bounds are required."
            );
        }
        validatePriceAgainstTick(price, spec.getTickSize(), "price", "INVALID_ORDER_PRICE", "ORDER_PRICE_TICK_MISMATCH");

        if (requirePositiveStopLoss || stopLossPrice != null) {
            if (stopLossPrice != null) {
                validatePriceAgainstTick(
                    stopLossPrice,
                    spec.getTickSize(),
                    "stopLossPrice",
                    "INVALID_STOP_LOSS_PRICE",
                    "ORDER_STOP_LOSS_TICK_MISMATCH"
                );
            }
        }

        if (quantity == null || quantity.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessRuleViolationException(
                "INVALID_ORDER_QUANTITY",
                "Order quantity must be strictly positive."
            );
        }
        int qtyScale = safeSignificantScale(quantity);
        if (qtyScale > MAX_QTY_SCALE) {
            throw new BusinessRuleViolationException(
                "INVALID_ORDER_QUANTITY_PRECISION",
                "Order quantity exceeds maximum allowed decimal precision (" + MAX_QTY_SCALE + "): " + quantity.toPlainString()
            );
        }
        if (quantity.compareTo(spec.getMinOrderQty()) < 0) {
            throw new BusinessRuleViolationException(
                "ORDER_BELOW_MIN_QTY",
                "Order quantity " + quantity.toPlainString() + " is below contract minOrderQty "
                    + spec.getMinOrderQty().toPlainString() + "."
            );
        }
        if (!isExactMultiple(quantity, spec.getLotSize())) {
            throw new BusinessRuleViolationException(
                "ORDER_QUANTITY_LOT_MISMATCH",
                "Order quantity " + quantity.toPlainString() + " does not conform to contract lotSize "
                    + spec.getLotSize().toPlainString() + "."
            );
        }
    }

    private static void validatePriceAgainstTick(
        BigDecimal value,
        BigDecimal tickSize,
        String fieldName,
        String invalidCode,
        String tickMismatchCode
    ) {
        if (value == null || value.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessRuleViolationException(invalidCode, fieldName + " must be strictly positive.");
        }
        int priceScale = safeSignificantScale(value);
        if (priceScale > MAX_PRICE_SCALE) {
            throw new BusinessRuleViolationException(
                "INVALID_ORDER_PRICE_PRECISION",
                fieldName + " exceeds maximum allowed decimal precision (" + MAX_PRICE_SCALE + "): " + value.toPlainString()
            );
        }
        if (!isExactMultiple(value, tickSize)) {
            throw new BusinessRuleViolationException(
                tickMismatchCode,
                fieldName + " " + value.toPlainString() + " does not conform to contract tickSize "
                    + tickSize.toPlainString() + "."
            );
        }
    }

    private static int safeSignificantScale(BigDecimal value) {
        try {
            BigDecimal stripped = value.stripTrailingZeros();
            return Math.max(0, stripped.scale());
        } catch (ArithmeticException ex) {
            throw new BusinessRuleViolationException("INVALID_ORDER_PRECISION", "Numeric value scale overflow.");
        }
    }

    private static boolean isExactMultiple(BigDecimal value, BigDecimal step) {
        try {
            return value.remainder(step).compareTo(BigDecimal.ZERO) == 0;
        } catch (ArithmeticException ex) {
            throw new BusinessRuleViolationException("INVALID_ORDER_PRECISION", "Precision modulus overflow.");
        }
    }

    public static String toCanonicalApprovedSymbol(String rawInstrumentSymbol) {
        if (rawInstrumentSymbol == null) {
            return null;
        }
        return switch (rawInstrumentSymbol.trim().toUpperCase(Locale.ROOT)) {
            case "BTC", "BTCUSD" -> "BTC";
            case "ETH", "ETHUSD" -> "ETH";
            case "PAXG", "PAXGUSD" -> "PAXG";
            default -> null;
        };
    }
}
