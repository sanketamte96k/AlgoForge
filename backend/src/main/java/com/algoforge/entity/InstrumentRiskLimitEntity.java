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
    name = "instrument_risk_limits",
    uniqueConstraints = @UniqueConstraint(
        name = "uq_irl_rc_inst",
        columnNames = {"risk_configuration_id", "instrument_id"}
    )
)
public class InstrumentRiskLimitEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "risk_configuration_id", nullable = false, updatable = false)
    private RiskConfigurationEntity riskConfiguration;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "instrument_id", nullable = false, updatable = false)
    private InstrumentEntity instrument;

    @Column(name = "max_instrument_exposure_pct", nullable = false, precision = 10, scale = 4)
    private BigDecimal maxInstrumentExposurePct;

    @Column(name = "max_instrument_leverage", nullable = false, precision = 10, scale = 4)
    private BigDecimal maxInstrumentLeverage;

    @Column(name = "max_allowed_slippage_bps", nullable = false, precision = 12, scale = 6)
    private BigDecimal maxAllowedSlippageBps;

    @Column(name = "created_at_utc", nullable = false, updatable = false)
    private Instant createdAtUtc;

    @Column(name = "updated_at_utc", nullable = false)
    private Instant updatedAtUtc;

    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();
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

    public InstrumentEntity getInstrument() {
        return instrument;
    }

    public void setInstrument(InstrumentEntity instrument) {
        this.instrument = instrument;
    }

    public BigDecimal getMaxInstrumentExposurePct() {
        return maxInstrumentExposurePct;
    }

    public void setMaxInstrumentExposurePct(BigDecimal maxInstrumentExposurePct) {
        this.maxInstrumentExposurePct = maxInstrumentExposurePct;
    }

    public BigDecimal getMaxInstrumentLeverage() {
        return maxInstrumentLeverage;
    }

    public void setMaxInstrumentLeverage(BigDecimal maxInstrumentLeverage) {
        this.maxInstrumentLeverage = maxInstrumentLeverage;
    }

    public BigDecimal getMaxAllowedSlippageBps() {
        return maxAllowedSlippageBps;
    }

    public void setMaxAllowedSlippageBps(BigDecimal maxAllowedSlippageBps) {
        this.maxAllowedSlippageBps = maxAllowedSlippageBps;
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
        InstrumentRiskLimitEntity that = (InstrumentRiskLimitEntity) o;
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
        return "InstrumentRiskLimitEntity{id=" + id + ", maxInstrumentExposurePct=" + maxInstrumentExposurePct + ", maxInstrumentLeverage=" + maxInstrumentLeverage + "}";
    }
}
