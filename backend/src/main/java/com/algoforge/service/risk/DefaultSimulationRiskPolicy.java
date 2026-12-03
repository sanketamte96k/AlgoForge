package com.algoforge.service.risk;

import com.algoforge.entity.RiskConfigurationEntity;
import com.algoforge.service.risk.dto.RiskDtos.SimulationRiskPolicyDefaultsResponse;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * Authoritative initial paper/simulation risk defaults from Phase 16.4.2.7 specification.
 * These are simulation defaults only and never override database-stored approved configurations
 * or imply live trading approval.
 */
public final class DefaultSimulationRiskPolicy {

    public static final BigDecimal RISK_PER_TRADE_PCT = new BigDecimal("0.5000");
    public static final BigDecimal DAILY_LOSS_LIMIT_PCT = new BigDecimal("2.0000");
    public static final BigDecimal EMERGENCY_LOSS_LIMIT_PCT = new BigDecimal("3.0000");
    public static final BigDecimal MAX_PORTFOLIO_DRAWDOWN_PCT = new BigDecimal("8.0000");
    public static final BigDecimal MAX_MARGIN_UTILIZATION_PCT = new BigDecimal("30.0000");
    public static final BigDecimal MAX_SINGLE_INSTRUMENT_ALLOCATION_PCT = new BigDecimal("40.0000");
    public static final BigDecimal MAX_BTC_ETH_COMBINED_ALLOCATION_PCT = new BigDecimal("60.0000");
    public static final BigDecimal DEFAULT_PAPER_MAX_LEVERAGE = new BigDecimal("5.0000");
    public static final BigDecimal DEFAULT_MIN_LIQUIDATION_BUFFER_PCT = new BigDecimal("5.0000");
    public static final BigDecimal DEFAULT_CORRELATION_THRESHOLD = new BigDecimal("0.7000");
    public static final BigDecimal DEFAULT_MAX_CORRELATED_EXPOSURE_PCT = new BigDecimal("60.0000");

    public static final String CORRELATION_CAPABILITY_NOT_IMPLEMENTED = "NOT_IMPLEMENTED";
    public static final String CORRELATION_CAPABILITY_NOTE =
        "Correlation-adjusted exposure is NOT_IMPLEMENTED pending multi-asset historical return methodology; "
            + "no synthetic correlation scores are calculated.";
    public static final String SIMULATION_DISCLAIMER =
        "Initial simulation/paper defaults only; never live-approved limits.";

    private DefaultSimulationRiskPolicy() {
    }

    public static SimulationRiskPolicyDefaultsResponse toResponse() {
        return new SimulationRiskPolicyDefaultsResponse(
            RISK_PER_TRADE_PCT,
            DAILY_LOSS_LIMIT_PCT,
            EMERGENCY_LOSS_LIMIT_PCT,
            MAX_PORTFOLIO_DRAWDOWN_PCT,
            MAX_MARGIN_UTILIZATION_PCT,
            MAX_SINGLE_INSTRUMENT_ALLOCATION_PCT,
            MAX_BTC_ETH_COMBINED_ALLOCATION_PCT,
            CORRELATION_CAPABILITY_NOT_IMPLEMENTED,
            SIMULATION_DISCLAIMER
        );
    }

    public static List<String> detectDiscrepancies(RiskConfigurationEntity cfg) {
        List<String> diffs = new ArrayList<>();
        comparePct(diffs, "riskPerTradePct", cfg.getRiskPerTradePct(), RISK_PER_TRADE_PCT);
        comparePct(diffs, "dailyLossLimitPct", cfg.getDailyLossLimitPct(), DAILY_LOSS_LIMIT_PCT);
        comparePct(diffs, "emergencyLossLimitPct", cfg.getEmergencyLossLimitPct(), EMERGENCY_LOSS_LIMIT_PCT);
        comparePct(diffs, "maxPortfolioDrawdownPct", cfg.getMaxPortfolioDrawdownPct(), MAX_PORTFOLIO_DRAWDOWN_PCT);
        comparePct(diffs, "maxMarginUtilizationPct", cfg.getMaxMarginUtilizationPct(), MAX_MARGIN_UTILIZATION_PCT);
        return diffs;
    }

    private static void comparePct(List<String> diffs, String field, BigDecimal actual, BigDecimal baseline) {
        if (actual == null || actual.compareTo(baseline) != 0) {
            diffs.add(
                field + ": db=" + (actual == null ? "null" : actual.toPlainString())
                    + " vs simulationDefault=" + baseline.toPlainString()
            );
        }
    }
}
