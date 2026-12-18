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
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import org.hibernate.proxy.HibernateProxy;

@Entity
@Table(name = "paper_portfolio_risk_watermarks")
public class PaperPortfolioRiskWatermarkEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "portfolio_id", nullable = false, updatable = false)
    private PortfolioEntity portfolio;

    @Column(name = "currency", nullable = false, updatable = false, length = 16)
    private String currency;

    @Column(name = "peak_equity", nullable = false, precision = 24, scale = 8)
    private BigDecimal peakEquity;

    @Column(name = "max_drawdown_pct", nullable = false, precision = 10, scale = 4)
    private BigDecimal maxDrawdownPct = BigDecimal.ZERO;

    @Column(name = "last_snapshot_id")
    private Long lastSnapshotId;

    @Column(name = "last_snapshot_at_utc")
    private Instant lastSnapshotAtUtc;

    @Column(name = "updated_at_utc", nullable = false)
    private Instant updatedAtUtc;

    @PrePersist
    @PreUpdate
    protected void touchTimestamp() {
        if (this.updatedAtUtc == null) {
            this.updatedAtUtc = Instant.now();
        }
    }

    public Long getId() { return id; }
    public PortfolioEntity getPortfolio() { return portfolio; }
    public void setPortfolio(PortfolioEntity portfolio) { this.portfolio = portfolio; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public BigDecimal getPeakEquity() { return peakEquity; }
    public void setPeakEquity(BigDecimal peakEquity) { this.peakEquity = peakEquity; }
    public BigDecimal getMaxDrawdownPct() { return maxDrawdownPct; }
    public void setMaxDrawdownPct(BigDecimal maxDrawdownPct) { this.maxDrawdownPct = maxDrawdownPct; }
    public Long getLastSnapshotId() { return lastSnapshotId; }
    public void setLastSnapshotId(Long lastSnapshotId) { this.lastSnapshotId = lastSnapshotId; }
    public Instant getLastSnapshotAtUtc() { return lastSnapshotAtUtc; }
    public void setLastSnapshotAtUtc(Instant lastSnapshotAtUtc) { this.lastSnapshotAtUtc = lastSnapshotAtUtc; }
    public Instant getUpdatedAtUtc() { return updatedAtUtc; }
    public void setUpdatedAtUtc(Instant updatedAtUtc) { this.updatedAtUtc = updatedAtUtc; }

    @Override
    public final boolean equals(Object o) {
        if (this == o) return true;
        if (o == null) return false;
        Class<?> oClass = o instanceof HibernateProxy ? ((HibernateProxy) o).getHibernateLazyInitializer().getPersistentClass() : o.getClass();
        Class<?> thisClass = this instanceof HibernateProxy ? ((HibernateProxy) this).getHibernateLazyInitializer().getPersistentClass() : getClass();
        if (thisClass != oClass) return false;
        PaperPortfolioRiskWatermarkEntity that = (PaperPortfolioRiskWatermarkEntity) o;
        return getId() != null && Objects.equals(getId(), that.getId());
    }

    @Override
    public final int hashCode() {
        return getClass().hashCode();
    }
}
