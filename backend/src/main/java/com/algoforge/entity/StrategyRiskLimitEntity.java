package com.algoforge.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import org.hibernate.proxy.HibernateProxy;

@Entity
@Table(
    name = "strategy_risk_limits",
    uniqueConstraints = @UniqueConstraint(
        name = "uq_srl_rc_ver",
        columnNames = {"risk_configuration_id", "strategy_version_id"}
    )
)
public class StrategyRiskLimitEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "risk_configuration_id", nullable = false, updatable = false)
    private RiskConfigurationEntity riskConfiguration;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "strategy_version_id", nullable = false, updatable = false)
    private StrategyVersionEntity strategyVersion;

    @Column(name = "max_strategy_allocation_pct", nullable = false, precision = 10, scale = 4)
    private BigDecimal maxStrategyAllocationPct;

    @Column(name = "max_strategy_leverage", nullable = false, precision = 10, scale = 4)
    private BigDecimal maxStrategyLeverage;

    @Column(name = "max_open_trades", nullable = false, columnDefinition = "SMALLINT UNSIGNED")
    private Short maxOpenTrades;

    @Column(name = "duplicate_cooldown_seconds", nullable = false)
    private Integer duplicateCooldownSeconds = 90;

    @Column(name = "created_at_utc", nullable = false, updatable = false)
    private Instant createdAtUtc;

    @Column(name = "updated_at_utc", nullable = false)
    private Instant updatedAtUtc;

    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();
        if (this.duplicateCooldownSeconds == null) {
            this.duplicateCooldownSeconds = 90;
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

    public RiskConfigurationEntity getRiskConfiguration() {
        return riskConfiguration;
    }

    public void setRiskConfiguration(RiskConfigurationEntity riskConfiguration) {
        this.riskConfiguration = riskConfiguration;
    }

    public StrategyVersionEntity getStrategyVersion() {
        return strategyVersion;
    }

    public void setStrategyVersion(StrategyVersionEntity strategyVersion) {
        this.strategyVersion = strategyVersion;
    }

    public BigDecimal getMaxStrategyAllocationPct() {
        return maxStrategyAllocationPct;
    }

    public void setMaxStrategyAllocationPct(BigDecimal maxStrategyAllocationPct) {
        this.maxStrategyAllocationPct = maxStrategyAllocationPct;
    }

    public BigDecimal getMaxStrategyLeverage() {
        return maxStrategyLeverage;
    }

    public void setMaxStrategyLeverage(BigDecimal maxStrategyLeverage) {
        this.maxStrategyLeverage = maxStrategyLeverage;
    }

    public Short getMaxOpenTrades() {
        return maxOpenTrades;
    }

    public void setMaxOpenTrades(Short maxOpenTrades) {
        this.maxOpenTrades = maxOpenTrades;
    }

    public Integer getDuplicateCooldownSeconds() {
        return duplicateCooldownSeconds;
    }

    public void setDuplicateCooldownSeconds(Integer duplicateCooldownSeconds) {
        this.duplicateCooldownSeconds = duplicateCooldownSeconds;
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
        StrategyRiskLimitEntity that = (StrategyRiskLimitEntity) o;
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
        return "StrategyRiskLimitEntity{id=" + id + ", maxStrategyAllocationPct=" + maxStrategyAllocationPct + ", maxOpenTrades=" + maxOpenTrades + "}";
    }
}
