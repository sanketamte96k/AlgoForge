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
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.proxy.HibernateProxy;
import org.hibernate.type.SqlTypes;

@Entity
@Table(
    name = "portfolio_snapshots",
    uniqueConstraints = @UniqueConstraint(name = "uq_psnap_port_time", columnNames = {"portfolio_id", "snapshot_at_utc"})
)
public class PortfolioSnapshotEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "portfolio_id", nullable = false, updatable = false)
    private PortfolioEntity portfolio;

    @Column(name = "reporting_currency", nullable = false, updatable = false, length = 16)
    private String reportingCurrency;

    @Column(name = "cash_balance_reporting", nullable = false, updatable = false, precision = 24, scale = 8)
    private BigDecimal cashBalanceReporting;

    @Column(name = "realized_net_pnl_reporting", nullable = false, updatable = false, precision = 24, scale = 8)
    private BigDecimal realizedNetPnlReporting;

    @Column(name = "unrealized_gross_pnl_reporting", nullable = false, updatable = false, precision = 24, scale = 8)
    private BigDecimal unrealizedGrossPnlReporting;

    @Column(name = "total_equity_reporting", nullable = false, updatable = false, precision = 24, scale = 8)
    private BigDecimal totalEquityReporting;

    @Column(name = "available_margin_reporting", nullable = false, updatable = false, precision = 24, scale = 8)
    private BigDecimal availableMarginReporting;

    @Column(name = "used_margin_reporting", nullable = false, updatable = false, precision = 24, scale = 8)
    private BigDecimal usedMarginReporting;

    @Column(name = "cumulative_net_pnl_reporting", nullable = false, updatable = false, precision = 24, scale = 8)
    private BigDecimal cumulativeNetPnlReporting;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "fx_rates_snapshot_json", updatable = false, columnDefinition = "JSON")
    private String fxRatesSnapshotJson;

    @Column(name = "snapshot_at_utc", nullable = false, updatable = false)
    private Instant snapshotAtUtc;

    public Long getId() {
        return id;
    }

    public PortfolioEntity getPortfolio() {
        return portfolio;
    }

    public void setPortfolio(PortfolioEntity portfolio) {
        this.portfolio = portfolio;
    }

    public String getReportingCurrency() {
        return reportingCurrency;
    }

    public void setReportingCurrency(String reportingCurrency) {
        this.reportingCurrency = reportingCurrency;
    }

    public BigDecimal getCashBalanceReporting() {
        return cashBalanceReporting;
    }

    public void setCashBalanceReporting(BigDecimal cashBalanceReporting) {
        this.cashBalanceReporting = cashBalanceReporting;
    }

    public BigDecimal getRealizedNetPnlReporting() {
        return realizedNetPnlReporting;
    }

    public void setRealizedNetPnlReporting(BigDecimal realizedNetPnlReporting) {
        this.realizedNetPnlReporting = realizedNetPnlReporting;
    }

    public BigDecimal getUnrealizedGrossPnlReporting() {
        return unrealizedGrossPnlReporting;
    }

    public void setUnrealizedGrossPnlReporting(BigDecimal unrealizedGrossPnlReporting) {
        this.unrealizedGrossPnlReporting = unrealizedGrossPnlReporting;
    }

    public BigDecimal getTotalEquityReporting() {
        return totalEquityReporting;
    }

    public void setTotalEquityReporting(BigDecimal totalEquityReporting) {
        this.totalEquityReporting = totalEquityReporting;
    }

    public BigDecimal getAvailableMarginReporting() {
        return availableMarginReporting;
    }

    public void setAvailableMarginReporting(BigDecimal availableMarginReporting) {
        this.availableMarginReporting = availableMarginReporting;
    }

    public BigDecimal getUsedMarginReporting() {
        return usedMarginReporting;
    }

    public void setUsedMarginReporting(BigDecimal usedMarginReporting) {
        this.usedMarginReporting = usedMarginReporting;
    }

    public BigDecimal getCumulativeNetPnlReporting() {
        return cumulativeNetPnlReporting;
    }

    public void setCumulativeNetPnlReporting(BigDecimal cumulativeNetPnlReporting) {
        this.cumulativeNetPnlReporting = cumulativeNetPnlReporting;
    }

    public String getFxRatesSnapshotJson() {
        return fxRatesSnapshotJson;
    }

    public void setFxRatesSnapshotJson(String fxRatesSnapshotJson) {
        this.fxRatesSnapshotJson = fxRatesSnapshotJson;
    }

    public Instant getSnapshotAtUtc() {
        return snapshotAtUtc;
    }

    public void setSnapshotAtUtc(Instant snapshotAtUtc) {
        this.snapshotAtUtc = snapshotAtUtc;
    }

    @Override
    public final boolean equals(Object o) {
        if (this == o) return true;
        if (o == null) return false;
        Class<?> oClass = o instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : o.getClass();
        Class<?> thisClass = this instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : this.getClass();
        if (thisClass != oClass) return false;
        PortfolioSnapshotEntity that = (PortfolioSnapshotEntity) o;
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
        return "PortfolioSnapshotEntity{id=" + id + ", reportingCurrency='" + reportingCurrency + "', snapshotAtUtc=" + snapshotAtUtc + "}";
    }
}
