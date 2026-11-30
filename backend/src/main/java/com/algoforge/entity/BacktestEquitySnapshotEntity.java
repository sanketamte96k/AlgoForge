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
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import org.hibernate.proxy.HibernateProxy;

@Entity
@Table(name = "backtest_equity_snapshots")
public class BacktestEquitySnapshotEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "backtest_run_id", nullable = false, updatable = false)
    private BacktestRunEntity backtestRun;

    @Column(name = "snapshot_time_utc", nullable = false, updatable = false)
    private Instant snapshotTimeUtc;

    @Column(name = "equity", nullable = false, updatable = false, precision = 24, scale = 8)
    private BigDecimal equity;

    @Column(name = "cumulative_net_pnl", nullable = false, updatable = false, precision = 24, scale = 8)
    private BigDecimal cumulativeNetPnl;

    @Column(name = "drawdown_pct", nullable = false, updatable = false, precision = 10, scale = 4)
    private BigDecimal drawdownPct;

    public Long getId() {
        return id;
    }

    public BacktestRunEntity getBacktestRun() {
        return backtestRun;
    }

    public void setBacktestRun(BacktestRunEntity backtestRun) {
        this.backtestRun = backtestRun;
    }

    public Instant getSnapshotTimeUtc() {
        return snapshotTimeUtc;
    }

    public void setSnapshotTimeUtc(Instant snapshotTimeUtc) {
        this.snapshotTimeUtc = snapshotTimeUtc;
    }

    public BigDecimal getEquity() {
        return equity;
    }

    public void setEquity(BigDecimal equity) {
        this.equity = equity;
    }

    public BigDecimal getCumulativeNetPnl() {
        return cumulativeNetPnl;
    }

    public void setCumulativeNetPnl(BigDecimal cumulativeNetPnl) {
        this.cumulativeNetPnl = cumulativeNetPnl;
    }

    public BigDecimal getDrawdownPct() {
        return drawdownPct;
    }

    public void setDrawdownPct(BigDecimal drawdownPct) {
        this.drawdownPct = drawdownPct;
    }

    @Override
    public final boolean equals(Object o) {
        if (this == o) return true;
        if (o == null) return false;
        Class<?> oClass = o instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : o.getClass();
        Class<?> thisClass = this instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : this.getClass();
        if (thisClass != oClass) return false;
        BacktestEquitySnapshotEntity that = (BacktestEquitySnapshotEntity) o;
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
        return "BacktestEquitySnapshotEntity{id=" + id + ", snapshotTimeUtc=" + snapshotTimeUtc + ", equity=" + equity + "}";
    }
}
