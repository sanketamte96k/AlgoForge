package com.algoforge.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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
import org.hibernate.proxy.HibernateProxy;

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
