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
    name = "portfolio_risk_limits",
    uniqueConstraints = @UniqueConstraint(
        name = "uq_prl_rc_port",
        columnNames = {"risk_configuration_id", "portfolio_id"}
    )
)
public class PortfolioRiskLimitEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "risk_configuration_id", nullable = false, updatable = false)
    private RiskConfigurationEntity riskConfiguration;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "portfolio_id", nullable = false, updatable = false)
    private PortfolioEntity portfolio;

    @Column(name = "max_concurrent_positions", nullable = false, columnDefinition = "SMALLINT UNSIGNED")
    private Short maxConcurrentPositions;

    @Column(name = "max_gross_notional_pct", nullable = false, precision = 10, scale = 4)
    private BigDecimal maxGrossNotionalPct;

    @Column(name = "max_net_exposure_pct", nullable = false, precision = 10, scale = 4)
    private BigDecimal maxNetExposurePct;

    @Column(name = "auto_flatten_on_emergency", nullable = false)
    private Boolean autoFlattenOnEmergency = Boolean.FALSE;

    @Column(name = "created_at_utc", nullable = false, updatable = false)
    private Instant createdAtUtc;

    @Column(name = "updated_at_utc", nullable = false)
    private Instant updatedAtUtc;

    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();
        if (this.autoFlattenOnEmergency == null) {
            this.autoFlattenOnEmergency = Boolean.FALSE;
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

    public PortfolioEntity getPortfolio() {
        return portfolio;
    }

    public void setPortfolio(PortfolioEntity portfolio) {
        this.portfolio = portfolio;
    }

    public Short getMaxConcurrentPositions() {
        return maxConcurrentPositions;
    }

    public void setMaxConcurrentPositions(Short maxConcurrentPositions) {
        this.maxConcurrentPositions = maxConcurrentPositions;
    }

    public BigDecimal getMaxGrossNotionalPct() {
        return maxGrossNotionalPct;
    }

    public void setMaxGrossNotionalPct(BigDecimal maxGrossNotionalPct) {
        this.maxGrossNotionalPct = maxGrossNotionalPct;
    }

    public BigDecimal getMaxNetExposurePct() {
        return maxNetExposurePct;
    }

    public void setMaxNetExposurePct(BigDecimal maxNetExposurePct) {
        this.maxNetExposurePct = maxNetExposurePct;
    }

    public Boolean getAutoFlattenOnEmergency() {
        return autoFlattenOnEmergency;
    }

    public void setAutoFlattenOnEmergency(Boolean autoFlattenOnEmergency) {
        this.autoFlattenOnEmergency = autoFlattenOnEmergency;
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
        PortfolioRiskLimitEntity that = (PortfolioRiskLimitEntity) o;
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
        return "PortfolioRiskLimitEntity{id=" + id + ", maxConcurrentPositions=" + maxConcurrentPositions + ", maxGrossNotionalPct=" + maxGrossNotionalPct + "}";
    }
}
