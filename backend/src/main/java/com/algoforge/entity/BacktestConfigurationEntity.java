package com.algoforge.entity;

import com.algoforge.common.persistence.StrategyTimeframeConverter;
import com.algoforge.enums.BacktestConflictPolicy;
import com.algoforge.enums.BacktestExecutionTiming;
import com.algoforge.enums.BacktestIncompleteDataPolicy;
import com.algoforge.enums.BacktestRunMode;
import com.algoforge.enums.StrategyTimeframe;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.proxy.HibernateProxy;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "backtest_configurations")
public class BacktestConfigurationEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "backtest_run_id", nullable = false, unique = true, updatable = false)
    private BacktestRunEntity backtestRun;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "exchange_contract_spec_id", updatable = false)
    private ExchangeContractSpecEntity exchangeContractSpec;

    @Convert(converter = StrategyTimeframeConverter.class)
    @Column(name = "timeframe", nullable = false, updatable = false, columnDefinition = "ENUM('1m','5m','15m','30m','1h','4h','1d')")
    private StrategyTimeframe timeframe = StrategyTimeframe.H1;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "instruments_json", updatable = false, columnDefinition = "JSON")
    private String instrumentsJson;

    @Enumerated(EnumType.STRING)
    @Column(name = "run_mode", nullable = false, updatable = false, columnDefinition = "ENUM('FULL','IN_SAMPLE','OUT_OF_SAMPLE','WALK_FORWARD')")
    private BacktestRunMode runMode = BacktestRunMode.FULL;

    @Enumerated(EnumType.STRING)
    @Column(name = "execution_timing", nullable = false, updatable = false, columnDefinition = "ENUM('NEXT_BAR_OPEN','SIGNAL_BAR_CLOSE')")
    private BacktestExecutionTiming executionTiming = BacktestExecutionTiming.NEXT_BAR_OPEN;

    @Enumerated(EnumType.STRING)
    @Column(name = "same_bar_conflict_policy", nullable = false, updatable = false, columnDefinition = "ENUM('CONSERVATIVE_STOP_FIRST')")
    private BacktestConflictPolicy sameBarConflictPolicy = BacktestConflictPolicy.CONSERVATIVE_STOP_FIRST;

    @Enumerated(EnumType.STRING)
    @Column(name = "incomplete_data_policy", nullable = false, updatable = false, columnDefinition = "ENUM('REJECT','MARK_DEGRADED')")
    private BacktestIncompleteDataPolicy incompleteDataPolicy = BacktestIncompleteDataPolicy.REJECT;

    @Column(name = "start_date_utc", nullable = false, updatable = false)
    private Instant startDateUtc;

    @Column(name = "end_date_utc", nullable = false, updatable = false)
    private Instant endDateUtc;

    @Column(name = "simulated_starting_equity", nullable = false, updatable = false, precision = 24, scale = 8)
    private BigDecimal simulatedStartingEquity;

    @Column(name = "settlement_currency", nullable = false, updatable = false, length = 16)
    private String settlementCurrency;

    @Column(name = "maker_fee_bps", nullable = false, updatable = false, precision = 12, scale = 6)
    private BigDecimal makerFeeBps;

    @Column(name = "taker_fee_bps", nullable = false, updatable = false, precision = 12, scale = 6)
    private BigDecimal takerFeeBps;

    @Column(name = "slippage_bps", nullable = false, updatable = false, precision = 12, scale = 6)
    private BigDecimal slippageBps;

    @Column(name = "include_funding", nullable = false, updatable = false)
    private Boolean includeFunding = Boolean.TRUE;

    @Column(name = "risk_per_trade_pct", nullable = false, updatable = false, precision = 10, scale = 4)
    private BigDecimal riskPerTradePct;

    @Column(name = "max_leverage", nullable = false, updatable = false, precision = 10, scale = 4)
    private BigDecimal maxLeverage;

    @Column(name = "max_daily_loss_pct", nullable = false, updatable = false, precision = 10, scale = 4)
    private BigDecimal maxDailyLossPct = new BigDecimal("2.0000");

    @Column(name = "emergency_loss_pct", nullable = false, updatable = false, precision = 10, scale = 4)
    private BigDecimal emergencyLossPct = new BigDecimal("3.0000");

    @Column(name = "max_drawdown_pct", nullable = false, updatable = false, precision = 10, scale = 4)
    private BigDecimal maxDrawdownPct = new BigDecimal("8.0000");

    @Column(name = "max_margin_utilization_pct", nullable = false, updatable = false, precision = 10, scale = 4)
    private BigDecimal maxMarginUtilizationPct = new BigDecimal("30.0000");

    @Column(name = "max_instrument_exposure_pct", nullable = false, updatable = false, precision = 10, scale = 4)
    private BigDecimal maxInstrumentExposurePct = new BigDecimal("40.0000");

    @Column(name = "max_btc_eth_exposure_pct", nullable = false, updatable = false, precision = 10, scale = 4)
    private BigDecimal maxBtcEthExposurePct = new BigDecimal("60.0000");

    @Column(name = "strategy_version_semver", updatable = false, length = 32)
    private String strategyVersionSemver;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "strategy_spec_hash", updatable = false, length = 64, columnDefinition = "CHAR(64)")
    private String strategySpecHash;

    @Column(name = "created_at_utc", nullable = false, updatable = false)
    private Instant createdAtUtc;

    @Column(name = "updated_at_utc", nullable = false)
    private Instant updatedAtUtc;

    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();
        if (this.includeFunding == null) {
            this.includeFunding = Boolean.TRUE;
        }
        if (this.createdAtUtc == null) {
            this.createdAtUtc = now;
        }
        this.updatedAtUtc = now;
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAtUtc = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public BacktestRunEntity getBacktestRun() {
        return backtestRun;
    }

    public void setBacktestRun(BacktestRunEntity backtestRun) {
        this.backtestRun = backtestRun;
    }

    public ExchangeContractSpecEntity getExchangeContractSpec() {
        return exchangeContractSpec;
    }

    public void setExchangeContractSpec(ExchangeContractSpecEntity exchangeContractSpec) {
        this.exchangeContractSpec = exchangeContractSpec;
    }

    public Instant getStartDateUtc() {
        return startDateUtc;
    }

    public void setStartDateUtc(Instant startDateUtc) {
        this.startDateUtc = startDateUtc;
    }

    public Instant getEndDateUtc() {
        return endDateUtc;
    }

    public void setEndDateUtc(Instant endDateUtc) {
        this.endDateUtc = endDateUtc;
    }

    public BigDecimal getSimulatedStartingEquity() {
        return simulatedStartingEquity;
    }

    public void setSimulatedStartingEquity(BigDecimal simulatedStartingEquity) {
        this.simulatedStartingEquity = simulatedStartingEquity;
    }

    public String getSettlementCurrency() {
        return settlementCurrency;
    }

    public void setSettlementCurrency(String settlementCurrency) {
        this.settlementCurrency = settlementCurrency;
    }

    public BigDecimal getMakerFeeBps() {
        return makerFeeBps;
    }

    public void setMakerFeeBps(BigDecimal makerFeeBps) {
        this.makerFeeBps = makerFeeBps;
    }

    public BigDecimal getTakerFeeBps() {
        return takerFeeBps;
    }

    public void setTakerFeeBps(BigDecimal takerFeeBps) {
        this.takerFeeBps = takerFeeBps;
    }

    public BigDecimal getSlippageBps() {
        return slippageBps;
    }

    public void setSlippageBps(BigDecimal slippageBps) {
        this.slippageBps = slippageBps;
    }

    public Boolean getIncludeFunding() {
        return includeFunding;
    }

    public void setIncludeFunding(Boolean includeFunding) {
        this.includeFunding = includeFunding;
    }

    public BigDecimal getRiskPerTradePct() {
        return riskPerTradePct;
    }

    public void setRiskPerTradePct(BigDecimal riskPerTradePct) {
        this.riskPerTradePct = riskPerTradePct;
    }

    public BigDecimal getMaxLeverage() {
        return maxLeverage;
    }

    public void setMaxLeverage(BigDecimal maxLeverage) {
        this.maxLeverage = maxLeverage;
    }

    public StrategyTimeframe getTimeframe() {
        return timeframe;
    }

    public void setTimeframe(StrategyTimeframe timeframe) {
        this.timeframe = timeframe;
    }

    public String getInstrumentsJson() {
        return instrumentsJson;
    }

    public void setInstrumentsJson(String instrumentsJson) {
        this.instrumentsJson = instrumentsJson;
    }

    public BacktestRunMode getRunMode() {
        return runMode;
    }

    public void setRunMode(BacktestRunMode runMode) {
        this.runMode = runMode;
    }

    public BacktestExecutionTiming getExecutionTiming() {
        return executionTiming;
    }

    public void setExecutionTiming(BacktestExecutionTiming executionTiming) {
        this.executionTiming = executionTiming;
    }

    public BacktestConflictPolicy getSameBarConflictPolicy() {
        return sameBarConflictPolicy;
    }

    public void setSameBarConflictPolicy(BacktestConflictPolicy sameBarConflictPolicy) {
        this.sameBarConflictPolicy = sameBarConflictPolicy;
    }

    public BacktestIncompleteDataPolicy getIncompleteDataPolicy() {
        return incompleteDataPolicy;
    }

    public void setIncompleteDataPolicy(BacktestIncompleteDataPolicy incompleteDataPolicy) {
        this.incompleteDataPolicy = incompleteDataPolicy;
    }

    public BigDecimal getMaxDailyLossPct() {
        return maxDailyLossPct;
    }

    public void setMaxDailyLossPct(BigDecimal maxDailyLossPct) {
        this.maxDailyLossPct = maxDailyLossPct;
    }

    public BigDecimal getEmergencyLossPct() {
        return emergencyLossPct;
    }

    public void setEmergencyLossPct(BigDecimal emergencyLossPct) {
        this.emergencyLossPct = emergencyLossPct;
    }

    public BigDecimal getMaxDrawdownPct() {
        return maxDrawdownPct;
    }

    public void setMaxDrawdownPct(BigDecimal maxDrawdownPct) {
        this.maxDrawdownPct = maxDrawdownPct;
    }

    public BigDecimal getMaxMarginUtilizationPct() {
        return maxMarginUtilizationPct;
    }

    public void setMaxMarginUtilizationPct(BigDecimal maxMarginUtilizationPct) {
        this.maxMarginUtilizationPct = maxMarginUtilizationPct;
    }

    public BigDecimal getMaxInstrumentExposurePct() {
        return maxInstrumentExposurePct;
    }

    public void setMaxInstrumentExposurePct(BigDecimal maxInstrumentExposurePct) {
        this.maxInstrumentExposurePct = maxInstrumentExposurePct;
    }

    public BigDecimal getMaxBtcEthExposurePct() {
        return maxBtcEthExposurePct;
    }

    public void setMaxBtcEthExposurePct(BigDecimal maxBtcEthExposurePct) {
        this.maxBtcEthExposurePct = maxBtcEthExposurePct;
    }

    public String getStrategyVersionSemver() {
        return strategyVersionSemver;
    }

    public void setStrategyVersionSemver(String strategyVersionSemver) {
        this.strategyVersionSemver = strategyVersionSemver;
    }

    public String getStrategySpecHash() {
        return strategySpecHash;
    }

    public void setStrategySpecHash(String strategySpecHash) {
        this.strategySpecHash = strategySpecHash;
    }

    public Instant getCreatedAtUtc() {
        return createdAtUtc;
    }

    public Instant getUpdatedAtUtc() {
        return updatedAtUtc;
    }

    @Override
    public final boolean equals(Object o) {
        if (this == o) return true;
        if (o == null) return false;
        Class<?> oClass = o instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : o.getClass();
        Class<?> thisClass = this instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : this.getClass();
        if (thisClass != oClass) return false;
        BacktestConfigurationEntity that = (BacktestConfigurationEntity) o;
        return id != null && Objects.equals(id, that.id);
    }

    @Override
    public final int hashCode() {
        return this instanceof HibernateProxy p
            ? p.getHibernateLazyInitializer().getPersistentClass().hashCode()
            : getClass().hashCode();
    }

    @Override
    public String toString() {
        return "BacktestConfigurationEntity{id=" + id + ", settlementCurrency='" + settlementCurrency + "'}";
    }
}
