package com.algoforge.service.risk;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.entity.OutboxEventEntity;
import com.algoforge.entity.RiskConfigurationEntity;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Pure unit tests verifying simulation risk policy defaults, database discrepancy detection,
 * BigDecimal ratio math, Asia/Kolkata (00:00 IST) UTC bounds, F-05 retry bounds, and unsupported
 * correlation capability status.
 */
class RiskCalculationSupportUnitTest {

    @Test
    void shouldExposeAuthoritativeSimulationDefaultsAndCorrelationNotImplemented() {
        var defaults = DefaultSimulationRiskPolicy.toResponse();
        assertEquals(0, new BigDecimal("0.5000").compareTo(defaults.riskPerTradePct()));
        assertEquals(0, new BigDecimal("2.0000").compareTo(defaults.dailyLossLimitPct()));
        assertEquals(0, new BigDecimal("3.0000").compareTo(defaults.emergencyLossLimitPct()));
        assertEquals(0, new BigDecimal("8.0000").compareTo(defaults.maxPortfolioDrawdownPct()));
        assertEquals(0, new BigDecimal("30.0000").compareTo(defaults.maxMarginUtilizationPct()));
        assertEquals(0, new BigDecimal("40.0000").compareTo(defaults.maxSingleInstrumentAllocationPct()));
        assertEquals(0, new BigDecimal("60.0000").compareTo(defaults.maxBtcEthCombinedAllocationPct()));
        assertEquals("NOT_IMPLEMENTED", defaults.correlationCapabilityStatus());
    }

    @Test
    void shouldReportDatabaseDiscrepanciesWithoutSilentlyOverwritingConfig() {
        RiskConfigurationEntity cfg = new RiskConfigurationEntity();
        cfg.setRiskPerTradePct(new BigDecimal("1.0000"));
        cfg.setDailyLossLimitPct(new BigDecimal("2.0000"));
        cfg.setEmergencyLossLimitPct(new BigDecimal("4.0000"));
        cfg.setMaxPortfolioDrawdownPct(new BigDecimal("8.0000"));
        cfg.setMaxMarginUtilizationPct(new BigDecimal("30.0000"));

        List<String> diffs = DefaultSimulationRiskPolicy.detectDiscrepancies(cfg);
        assertEquals(2, diffs.size());
        assertTrue(diffs.stream().anyMatch(d -> d.contains("riskPerTradePct") && d.contains("1.0000")));
        assertTrue(diffs.stream().anyMatch(d -> d.contains("emergencyLossLimitPct") && d.contains("4.0000")));
        assertEquals(0, new BigDecimal("1.0000").compareTo(cfg.getRiskPerTradePct()));
    }

    @Test
    void shouldEnforceF05BoundedOutboxRetryCounterUpTo127() {
        OutboxEventEntity outbox = new OutboxEventEntity();
        outbox.setRetryCount((byte) 126);

        byte incremented = RiskCalculationSupport.incrementRetryCountSafely(outbox);
        assertEquals((byte) 127, incremented);

        BusinessRuleViolationException ex = assertThrows(
            BusinessRuleViolationException.class,
            () -> RiskCalculationSupport.incrementRetryCountSafely(outbox)
        );
        assertEquals("RETRY_LIMIT_EXCEEDED", ex.getErrorCode());
    }

    @Test
    void shouldComputeIstDayBoundariesAndBtcEthClassificationAccurately() {
        LocalDate ist = LocalDate.of(2026, 6, 10);
        assertEquals(Instant.parse("2026-06-09T18:30:00Z"), RiskCalculationSupport.istDayStartUtc(ist));
        assertEquals(Instant.parse("2026-06-10T18:30:00Z"), RiskCalculationSupport.istDayEndExclusiveUtc(ist));
        assertEquals(ist, RiskCalculationSupport.istDateOf(Instant.parse("2026-06-09T18:30:00Z")));
        assertEquals(LocalDate.of(2026, 6, 9), RiskCalculationSupport.istDateOf(Instant.parse("2026-06-09T18:29:59Z")));

        assertTrue(RiskCalculationSupport.isBtcOrEthSymbol("BTCUSD"));
        assertTrue(RiskCalculationSupport.isBtcOrEthSymbol("ethusdt"));
        assertFalse(RiskCalculationSupport.isBtcOrEthSymbol("PAXGUSD"));

        assertEquals(
            new BigDecimal("8.0000"),
            RiskCalculationSupport.pctOf(new BigDecimal("800.00000000"), new BigDecimal("10000.00000000"))
        );
    }
}
