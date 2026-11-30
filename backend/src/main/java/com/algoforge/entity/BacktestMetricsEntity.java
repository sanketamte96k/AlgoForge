package com.algoforge.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import org.hibernate.proxy.HibernateProxy;

@Entity
@Table(name = "backtest_metrics")
public class BacktestMetricsEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "backtest_run_id", nullable = false, unique = true, updatable = false)
    private BacktestRunEntity backtestRun;

    @Column(name = "gross_pnl", nullable = false, precision = 24, scale = 8)
    private BigDecimal grossPnl;

    @Column(name = "total_fees", nullable = false, precision = 24, scale = 8)
    private BigDecimal totalFees;

    @Column(name = "total_funding", nullable = false, precision = 24, scale = 8)
    private BigDecimal totalFunding;

    @Column(name = "total_slippage", nullable = false, precision = 24, scale = 8)
    private BigDecimal totalSlippage;

    @Column(name = "net_pnl", nullable = false, precision = 24, scale = 8)
    private BigDecimal netPnl;

    @Column(name = "net_return_pct", nullable = false, precision = 10, scale = 4)
    private BigDecimal netReturnPct;

    @Column(name = "sharpe_ratio", nullable = false, precision = 10, scale = 4)
    private BigDecimal sharpeRatio;

    @Column(name = "sortino_ratio", nullable = false, precision = 10, scale = 4)
    private BigDecimal sortinoRatio;

    @Column(name = "calmar_ratio", nullable = false, precision = 10, scale = 4)
    private BigDecimal calmarRatio;

    @Column(name = "profit_factor", nullable = false, precision = 10, scale = 4)
    private BigDecimal profitFactor;

    @Column(name = "max_drawdown_pct", nullable = false, precision = 10, scale = 4)
    private BigDecimal maxDrawdownPct;

    @Column(name = "win_rate_pct", nullable = false, precision = 10, scale = 4)
    private BigDecimal winRatePct;

    @Column(name = "total_trades", nullable = false)
    private Integer totalTrades;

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

    public BacktestRunEntity getBacktestRun() {
        return backtestRun;
    }

    public void setBacktestRun(BacktestRunEntity backtestRun) {
        this.backtestRun = backtestRun;
    }

    public BigDecimal getGrossPnl() {
        return grossPnl;
    }

    public void setGrossPnl(BigDecimal grossPnl) {
        this.grossPnl = grossPnl;
    }

    public BigDecimal getTotalFees() {
        return totalFees;
    }

    public void setTotalFees(BigDecimal totalFees) {
        this.totalFees = totalFees;
    }

    public BigDecimal getTotalFunding() {
        return totalFunding;
    }

    public void setTotalFunding(BigDecimal totalFunding) {
        this.totalFunding = totalFunding;
    }

    public BigDecimal getTotalSlippage() {
        return totalSlippage;
    }

    public void setTotalSlippage(BigDecimal totalSlippage) {
        this.totalSlippage = totalSlippage;
    }

    public BigDecimal getNetPnl() {
        return netPnl;
    }

    public void setNetPnl(BigDecimal netPnl) {
        this.netPnl = netPnl;
    }

    public BigDecimal getNetReturnPct() {
        return netReturnPct;
    }

    public void setNetReturnPct(BigDecimal netReturnPct) {
        this.netReturnPct = netReturnPct;
    }

    public BigDecimal getSharpeRatio() {
        return sharpeRatio;
    }

    public void setSharpeRatio(BigDecimal sharpeRatio) {
        this.sharpeRatio = sharpeRatio;
    }

    public BigDecimal getSortinoRatio() {
        return sortinoRatio;
    }

    public void setSortinoRatio(BigDecimal sortinoRatio) {
        this.sortinoRatio = sortinoRatio;
    }

    public BigDecimal getCalmarRatio() {
        return calmarRatio;
    }

    public void setCalmarRatio(BigDecimal calmarRatio) {
        this.calmarRatio = calmarRatio;
    }

    public BigDecimal getProfitFactor() {
        return profitFactor;
    }

    public void setProfitFactor(BigDecimal profitFactor) {
        this.profitFactor = profitFactor;
    }

    public BigDecimal getMaxDrawdownPct() {
        return maxDrawdownPct;
    }

    public void setMaxDrawdownPct(BigDecimal maxDrawdownPct) {
        this.maxDrawdownPct = maxDrawdownPct;
    }

    public BigDecimal getWinRatePct() {
        return winRatePct;
    }

    public void setWinRatePct(BigDecimal winRatePct) {
        this.winRatePct = winRatePct;
    }

    public Integer getTotalTrades() {
        return totalTrades;
    }

    public void setTotalTrades(Integer totalTrades) {
        this.totalTrades = totalTrades;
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
        BacktestMetricsEntity that = (BacktestMetricsEntity) o;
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
        return "BacktestMetricsEntity{id=" + id + ", netPnl=" + netPnl + ", totalTrades=" + totalTrades + "}";
    }
}
