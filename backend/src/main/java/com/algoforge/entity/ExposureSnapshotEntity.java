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
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import org.hibernate.proxy.HibernateProxy;

@Entity
@Table(name = "exposure_snapshots")
public class ExposureSnapshotEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "portfolio_id", nullable = false, updatable = false)
    private PortfolioEntity portfolio;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "instrument_id", updatable = false)
    private InstrumentEntity instrument;

    @Column(name = "long_notional", nullable = false, updatable = false, precision = 24, scale = 8)
    private BigDecimal longNotional;

    @Column(name = "short_notional", nullable = false, updatable = false, precision = 24, scale = 8)
    private BigDecimal shortNotional;

    @Column(name = "net_notional", nullable = false, updatable = false, precision = 24, scale = 8)
    private BigDecimal netNotional;

    @Column(name = "gross_exposure_pct", nullable = false, updatable = false, precision = 10, scale = 4)
    private BigDecimal grossExposurePct;

    @Column(name = "correlation_adjusted_exposure_pct", nullable = false, updatable = false, precision = 10, scale = 4)
    private BigDecimal correlationAdjustedExposurePct;

    @Column(name = "captured_at_utc", nullable = false, updatable = false)
    private Instant capturedAtUtc;

    @PrePersist
    protected void onCreate() {
        if (this.capturedAtUtc == null) {
            this.capturedAtUtc = Instant.now();
        }
    }

    public Long getId() {
        return id;
    }

    public PortfolioEntity getPortfolio() {
        return portfolio;
    }

    public void setPortfolio(PortfolioEntity portfolio) {
        this.portfolio = portfolio;
    }

    public InstrumentEntity getInstrument() {
        return instrument;
    }

    public void setInstrument(InstrumentEntity instrument) {
        this.instrument = instrument;
    }

    public BigDecimal getLongNotional() {
        return longNotional;
    }

    public void setLongNotional(BigDecimal longNotional) {
        this.longNotional = longNotional;
    }

    public BigDecimal getShortNotional() {
        return shortNotional;
    }

    public void setShortNotional(BigDecimal shortNotional) {
        this.shortNotional = shortNotional;
    }

    public BigDecimal getNetNotional() {
        return netNotional;
    }

    public void setNetNotional(BigDecimal netNotional) {
        this.netNotional = netNotional;
    }

    public BigDecimal getGrossExposurePct() {
        return grossExposurePct;
    }

    public void setGrossExposurePct(BigDecimal grossExposurePct) {
        this.grossExposurePct = grossExposurePct;
    }

    public BigDecimal getCorrelationAdjustedExposurePct() {
        return correlationAdjustedExposurePct;
    }

    public void setCorrelationAdjustedExposurePct(BigDecimal correlationAdjustedExposurePct) {
        this.correlationAdjustedExposurePct = correlationAdjustedExposurePct;
    }

    public Instant getCapturedAtUtc() {
        return capturedAtUtc;
    }

    public void setCapturedAtUtc(Instant capturedAtUtc) {
        this.capturedAtUtc = capturedAtUtc;
    }

    @Override
    public final boolean equals(Object o) {
        if (this == o) return true;
        if (o == null) return false;
        Class<?> oClass = o instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : o.getClass();
        Class<?> thisClass = this instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : this.getClass();
        if (thisClass != oClass) return false;
        ExposureSnapshotEntity that = (ExposureSnapshotEntity) o;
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
        return "ExposureSnapshotEntity{id=" + id + ", grossExposurePct=" + grossExposurePct + ", capturedAtUtc=" + capturedAtUtc + "}";
    }
}
