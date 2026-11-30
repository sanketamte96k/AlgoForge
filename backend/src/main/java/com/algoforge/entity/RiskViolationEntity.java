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
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import org.hibernate.proxy.HibernateProxy;

@Entity
@Table(name = "risk_violations")
public class RiskViolationEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "risk_event_id", nullable = false, updatable = false)
    private RiskEventEntity riskEvent;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "risk_configuration_id", nullable = false, updatable = false)
    private RiskConfigurationEntity riskConfiguration;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "strategy_version_id", updatable = false)
    private StrategyVersionEntity strategyVersion;

    @Column(name = "rule_code", nullable = false, updatable = false, length = 64)
    private String ruleCode;

    @Column(name = "configured_limit", nullable = false, updatable = false, length = 64)
    private String configuredLimit;

    @Column(name = "observed_value", nullable = false, updatable = false, length = 64)
    private String observedValue;

    @Column(name = "breach_delta", updatable = false, length = 64)
    private String breachDelta;

    @Column(name = "created_at_utc", nullable = false, updatable = false)
    private Instant createdAtUtc;

    @PrePersist
    protected void onCreate() {
        if (this.createdAtUtc == null) {
            this.createdAtUtc = Instant.now();
        }
    }

    public Long getId() {
        return id;
    }

    public RiskEventEntity getRiskEvent() {
        return riskEvent;
    }

    public void setRiskEvent(RiskEventEntity riskEvent) {
        this.riskEvent = riskEvent;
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

    public String getRuleCode() {
        return ruleCode;
    }

    public void setRuleCode(String ruleCode) {
        this.ruleCode = ruleCode;
    }

    public String getConfiguredLimit() {
        return configuredLimit;
    }

    public void setConfiguredLimit(String configuredLimit) {
        this.configuredLimit = configuredLimit;
    }

    public String getObservedValue() {
        return observedValue;
    }

    public void setObservedValue(String observedValue) {
        this.observedValue = observedValue;
    }

    public String getBreachDelta() {
        return breachDelta;
    }

    public void setBreachDelta(String breachDelta) {
        this.breachDelta = breachDelta;
    }

    public Instant getCreatedAtUtc() {
        return createdAtUtc;
    }

    @Override
    public final boolean equals(Object o) {
        if (this == o) return true;
        if (o == null) return false;
        Class<?> oClass = o instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : o.getClass();
        Class<?> thisClass = this instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : this.getClass();
        if (thisClass != oClass) return false;
        RiskViolationEntity that = (RiskViolationEntity) o;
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
        return "RiskViolationEntity{id=" + id + ", ruleCode='" + ruleCode + "', observedValue='" + observedValue + "'}";
    }
}
