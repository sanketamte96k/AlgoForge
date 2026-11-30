package com.algoforge.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import org.hibernate.proxy.HibernateProxy;

@Entity
@Table(
    name = "asset_allocations",
    uniqueConstraints = @UniqueConstraint(name = "uq_aa_port_inst", columnNames = {"portfolio_id", "instrument_id"})
)
public class AssetAllocationEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "portfolio_id", nullable = false, updatable = false)
    private PortfolioEntity portfolio;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "instrument_id", nullable = false, updatable = false)
    private InstrumentEntity instrument;

    @Column(name = "target_weight_pct", nullable = false, precision = 10, scale = 4)
    private BigDecimal targetWeightPct;

    @Column(name = "reporting_currency", nullable = false, length = 16)
    private String reportingCurrency;

    @Column(name = "allocated_capital_reporting", nullable = false, precision = 24, scale = 8)
    private BigDecimal allocatedCapitalReporting;

    @Column(name = "actual_weight_pct", nullable = false, precision = 10, scale = 4)
    private BigDecimal actualWeightPct;

    @Column(name = "computed_at_utc", nullable = false)
    private Instant computedAtUtc;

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

    public BigDecimal getTargetWeightPct() {
        return targetWeightPct;
    }

    public void setTargetWeightPct(BigDecimal targetWeightPct) {
        this.targetWeightPct = targetWeightPct;
    }

    public String getReportingCurrency() {
        return reportingCurrency;
    }

    public void setReportingCurrency(String reportingCurrency) {
        this.reportingCurrency = reportingCurrency;
    }

    public BigDecimal getAllocatedCapitalReporting() {
        return allocatedCapitalReporting;
    }

    public void setAllocatedCapitalReporting(BigDecimal allocatedCapitalReporting) {
        this.allocatedCapitalReporting = allocatedCapitalReporting;
    }

    public BigDecimal getActualWeightPct() {
        return actualWeightPct;
    }

    public void setActualWeightPct(BigDecimal actualWeightPct) {
        this.actualWeightPct = actualWeightPct;
    }

    public Instant getComputedAtUtc() {
        return computedAtUtc;
    }

    public void setComputedAtUtc(Instant computedAtUtc) {
        this.computedAtUtc = computedAtUtc;
    }

    @Override
    public final boolean equals(Object o) {
        if (this == o) return true;
        if (o == null) return false;
        Class<?> oClass = o instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : o.getClass();
        Class<?> thisClass = this instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : this.getClass();
        if (thisClass != oClass) return false;
        AssetAllocationEntity that = (AssetAllocationEntity) o;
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
        return "AssetAllocationEntity{id=" + id + ", targetWeightPct=" + targetWeightPct + ", actualWeightPct=" + actualWeightPct + "}";
    }
}
