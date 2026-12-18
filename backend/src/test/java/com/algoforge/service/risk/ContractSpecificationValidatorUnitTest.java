package com.algoforge.service.risk;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.entity.ExchangeContractSpecEntity;
import com.algoforge.entity.InstrumentEntity;
import com.algoforge.enums.AssetClass;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** Deterministic unit tests for LOW-3-NULL-PREC authoritative contract metadata & precision rules. */
class ContractSpecificationValidatorUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");

    @Test
    void rejectsNullOrInconsistentContractMetadataWithoutDeferral() {
        InstrumentEntity btc = instrument(1L, "BTC", AssetClass.CRYPTO);
        InstrumentEntity eth = instrument(2L, "ETH", AssetClass.CRYPTO);
        InstrumentEntity paxg = instrument(3L, "PAXG", AssetClass.COMMODITY_TOKEN);

        assertDoesNotThrow(() -> ContractSpecificationValidator.validateAuthoritativeMetadata(
            validSpec(btc, "BTCUSD", 27L), btc, "INR", NOW));
        assertDoesNotThrow(() -> ContractSpecificationValidator.validateAuthoritativeMetadata(
            validSpec(eth, "ETHUSD", 3136L), eth, "INR", NOW));
        assertDoesNotThrow(() -> ContractSpecificationValidator.validateAuthoritativeMetadata(
            validSpec(paxg, "PAXGUSD", 123006L), paxg, "INR", NOW));

        ExchangeContractSpecEntity nullProductId = validSpec(btc, "BTCUSD", null);
        assertEquals("CONTRACT_SPEC_METADATA_INCOMPLETE", assertThrows(BusinessRuleViolationException.class, () ->
            ContractSpecificationValidator.validateAuthoritativeMetadata(nullProductId, btc, "INR", NOW)).getErrorCode());

        ExchangeContractSpecEntity wrongProductId = validSpec(btc, "BTCUSD", 3136L);
        assertEquals("CONTRACT_SPEC_PRODUCT_ID_MISMATCH", assertThrows(BusinessRuleViolationException.class, () ->
            ContractSpecificationValidator.validateAuthoritativeMetadata(wrongProductId, btc, "INR", NOW)).getErrorCode());

        ExchangeContractSpecEntity nullState = validSpec(btc, "BTCUSD", 27L);
        nullState.setProductState(null);
        assertEquals("CONTRACT_SPEC_METADATA_INCOMPLETE", assertThrows(BusinessRuleViolationException.class, () ->
            ContractSpecificationValidator.validateAuthoritativeMetadata(nullState, btc, "INR", NOW)).getErrorCode());

        ExchangeContractSpecEntity nullTrading = validSpec(btc, "BTCUSD", 27L);
        nullTrading.setTradingStatus("  ");
        assertEquals("CONTRACT_SPEC_METADATA_INCOMPLETE", assertThrows(BusinessRuleViolationException.class, () ->
            ContractSpecificationValidator.validateAuthoritativeMetadata(nullTrading, btc, "INR", NOW)).getErrorCode());

        ExchangeContractSpecEntity haltedTrading = validSpec(btc, "BTCUSD", 27L);
        haltedTrading.setTradingStatus("halted");
        assertEquals("CONTRACT_SPEC_INACTIVE", assertThrows(BusinessRuleViolationException.class, () ->
            ContractSpecificationValidator.validateAuthoritativeMetadata(haltedTrading, btc, "INR", NOW)).getErrorCode());

        ExchangeContractSpecEntity expired = validSpec(btc, "BTCUSD", 27L);
        expired.setEffectiveToUtc(NOW.minusSeconds(1));
        assertEquals("CONTRACT_SPEC_EXPIRED", assertThrows(BusinessRuleViolationException.class, () ->
            ContractSpecificationValidator.validateAuthoritativeMetadata(expired, btc, "INR", NOW)).getErrorCode());

        ExchangeContractSpecEntity future = validSpec(btc, "BTCUSD", 27L);
        future.setEffectiveFromUtc(NOW.plusSeconds(60));
        assertEquals("CONTRACT_SPEC_INACTIVE", assertThrows(BusinessRuleViolationException.class, () ->
            ContractSpecificationValidator.validateAuthoritativeMetadata(future, btc, "INR", NOW)).getErrorCode());

        ExchangeContractSpecEntity nullTick = validSpec(btc, "BTCUSD", 27L);
        nullTick.setTickSize(null);
        assertEquals("CONTRACT_SPEC_METADATA_INCOMPLETE", assertThrows(BusinessRuleViolationException.class, () ->
            ContractSpecificationValidator.validateAuthoritativeMetadata(nullTick, btc, "INR", NOW)).getErrorCode());

        ExchangeContractSpecEntity usdtSym = validSpec(btc, "BTCUSDT", 27L);
        assertEquals("UNSUPPORTED_CONTRACT_SYMBOL", assertThrows(BusinessRuleViolationException.class, () ->
            ContractSpecificationValidator.validateAuthoritativeMetadata(usdtSym, btc, "INR", NOW)).getErrorCode());

        ExchangeContractSpecEntity mismatched = validSpec(eth, "ETHUSD", 3136L);
        assertEquals("CONTRACT_SPEC_INSTRUMENT_MISMATCH", assertThrows(BusinessRuleViolationException.class, () ->
            ContractSpecificationValidator.validateAuthoritativeMetadata(mismatched, btc, "INR", NOW)).getErrorCode());
    }

    @Test
    void enforcesExactTickSizeLotSizeMinOrderQtyAndScaleWithoutSilentRounding() {
        InstrumentEntity btc = instrument(1L, "BTC", AssetClass.CRYPTO);
        ExchangeContractSpecEntity spec = validSpec(btc, "BTCUSD", 27L); // tick=0.50, lot=0.001, min=0.001

        assertDoesNotThrow(() -> ContractSpecificationValidator.validateOrderPrecision(
            spec, new BigDecimal("50000.50"), new BigDecimal("49500.00"), new BigDecimal("0.015"), true));

        assertEquals("ORDER_PRICE_TICK_MISMATCH", assertThrows(BusinessRuleViolationException.class, () ->
            ContractSpecificationValidator.validateOrderPrecision(
                spec, new BigDecimal("50000.25"), new BigDecimal("49500.00"), new BigDecimal("0.010"), true)).getErrorCode());

        assertEquals("ORDER_STOP_LOSS_TICK_MISMATCH", assertThrows(BusinessRuleViolationException.class, () ->
            ContractSpecificationValidator.validateOrderPrecision(
                spec, new BigDecimal("50000.50"), new BigDecimal("49500.10"), new BigDecimal("0.010"), true)).getErrorCode());

        assertEquals("ORDER_QUANTITY_LOT_MISMATCH", assertThrows(BusinessRuleViolationException.class, () ->
            ContractSpecificationValidator.validateOrderPrecision(
                spec, new BigDecimal("50000.50"), new BigDecimal("49500.00"), new BigDecimal("0.0015"), true)).getErrorCode());

        spec.setMinOrderQty(new BigDecimal("0.010000000000"));
        assertEquals("ORDER_BELOW_MIN_QTY", assertThrows(BusinessRuleViolationException.class, () ->
            ContractSpecificationValidator.validateOrderPrecision(
                spec, new BigDecimal("50000.50"), new BigDecimal("49500.00"), new BigDecimal("0.005"), true)).getErrorCode());

        assertEquals("INVALID_ORDER_PRICE_PRECISION", assertThrows(BusinessRuleViolationException.class, () ->
            ContractSpecificationValidator.validateOrderPrecision(
                spec, new BigDecimal("50000.123456789"), new BigDecimal("49500.00"), new BigDecimal("0.010"), true)).getErrorCode());

        assertEquals("INVALID_ORDER_QUANTITY_PRECISION", assertThrows(BusinessRuleViolationException.class, () ->
            ContractSpecificationValidator.validateOrderPrecision(
                spec, new BigDecimal("50000.50"), new BigDecimal("49500.00"), new BigDecimal("0.0100000000001"), true)).getErrorCode());
    }

    private static InstrumentEntity instrument(Long id, String sym, AssetClass cls) {
        InstrumentEntity e = new InstrumentEntity();
        ReflectionTestUtils.setField(e, "id", id);
        e.setExternalUuid(UUID.randomUUID());
        e.setSymbol(sym);
        e.setAssetName(sym);
        e.setAssetClass(cls);
        e.setIsSupported(Boolean.TRUE);
        return e;
    }

    private static ExchangeContractSpecEntity validSpec(InstrumentEntity inst, String exSym, Long prodId) {
        ExchangeContractSpecEntity s = new ExchangeContractSpecEntity();
        s.setExternalUuid(UUID.randomUUID());
        s.setInstrument(inst);
        s.setExchangeSymbol(exSym);
        s.setExchangeProductId(prodId);
        s.setProductState("live");
        s.setTradingStatus("operational");
        s.setEffectiveFromUtc(NOW.minusSeconds(3600));
        s.setEffectiveToUtc(null);
        s.setSettlementCurrency("INR");
        s.setContractMultiplier(new BigDecimal("0.001000000000"));
        s.setTickSize(new BigDecimal("0.50000000"));
        s.setLotSize(new BigDecimal("0.001000000000"));
        s.setMinOrderQty(new BigDecimal("0.001000000000"));
        s.setSpecVerified(Boolean.TRUE);
        return s;
    }
}
