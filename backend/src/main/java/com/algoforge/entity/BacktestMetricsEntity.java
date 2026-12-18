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
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.proxy.HibernateProxy;
import org.hibernate.type.SqlTypes;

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

    @Column(name = "final_equity", precision = 24, scale = 8)
    private BigDecimal finalEquity;

    @Column(name = "gross_profit", nullable = false, precision = 24, scale = 8)
    private BigDecimal grossProfit = BigDecimal.ZERO;

    @Column(name = "gross_loss", nullable = false, precision = 24, scale = 8)
    private BigDecimal grossLoss = BigDecimal.ZERO;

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

    @Column(name = "sharpe_ratio", precision = 10, scale = 4)
    private BigDecimal sharpeRatio;

    @Column(name = "sortino_ratio", precision = 10, scale = 4)
    private BigDecimal sortinoRatio;

    @Column(name = "calmar_ratio", precision = 10, scale = 4)
    private BigDecimal calmarRatio;

    @Column(name = "profit_factor", precision = 10, scale = 4)
    private BigDecimal profitFactor;

    @Column(name = "max_drawdown_pct", nullable = false, precision = 10, scale = 4)
    private BigDecimal maxDrawdownPct;

    @Column(name = "win_rate_pct", precision = 10, scale = 4)
    private BigDecimal winRatePct;

    @Column(name = "total_trades", nullable = false)
    private Integer totalTrades;

    @Column(name = "winning_trades", nullable = false)
    private Integer winningTrades = 0;

    @Column(name = "losing_trades", nullable = false)
    private Integer losingTrades = 0;

    @Column(name = "average_win", precision = 24, scale = 8)
    private BigDecimal averageWin;

    @Column(name = "average_loss", precision = 24, scale = 8)
    private BigDecimal averageLoss;

    @Column(name = "payoff_ratio", precision = 10, scale = 4)
    private BigDecimal payoffRatio;

    @Column(name = "expectancy_per_trade", precision = 24, scale = 8)
    private BigDecimal expectancyPerTrade;

    @Column(name = "cagr_pct", precision = 10, scale = 4)
    private BigDecimal cagrPct;

    @Column(name = "avg_holding_seconds")
    private Long avgHoldingSeconds;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "analytics_detail_json", columnDefinition = "JSON")
    private String analyticsDetailJson;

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

    public BigDecimal getFinalEquity() {
        return finalEquity;
    }

    public void setFinalEquity(BigDecimal finalEquity) {
        this.finalEquity = finalEquity;
    }

    public BigDecimal getGrossProfit() {
        return grossProfit;
    }

    public void setGrossProfit(BigDecimal grossProfit) {
        this.grossProfit = grossProfit;
    }

    public BigDecimal getGrossLoss() {
        return grossLoss;
    }

    public void setGrossLoss(BigDecimal grossLoss) {
        this.grossLoss = grossLoss;
    }

    public Integer getWinningTrades() {
        return winningTrades;
    }

    public void setWinningTrades(Integer winningTrades) {
        this.winningTrades = winningTrades;
    }

    public Integer getLosingTrades() {
        return losingTrades;
    }

    public void setLosingTrades(Integer losingTrades) {
        this.losingTrades = losingTrades;
    }

    public BigDecimal getAverageWin() {
        return averageWin;
    }

    public void setAverageWin(BigDecimal averageWin) {
        this.averageWin = averageWin;
    }

    public BigDecimal getAverageLoss() {
        return averageLoss;
    }

    public void setAverageLoss(BigDecimal averageLoss) {
        this.averageLoss = averageLoss;
    }

    public BigDecimal getPayoffRatio() {
        return payoffRatio;
    }

    public void setPayoffRatio(BigDecimal payoffRatio) {
        this.payoffRatio = payoffRatio;
    }

    public BigDecimal getExpectancyPerTrade() {
        return expectancyPerTrade;
    }

    public void setExpectancyPerTrade(BigDecimal expectancyPerTrade) {
        this.expectancyPerTrade = expectancyPerTrade;
    }

    public BigDecimal getCagrPct() {
        return cagrPct;
    }

    public void setCagrPct(BigDecimal cagrPct) {
        this.cagrPct = cagrPct;
    }

    public Long getAvgHoldingSeconds() {
        return avgHoldingSeconds;
    }

    public void setAvgHoldingSeconds(Long avgHoldingSeconds) {
        this.avgHoldingSeconds = avgHoldingSeconds;
    }

    public String getAnalyticsDetailJson() {
        return analyticsDetailJson;
    }

    public void setAnalyticsDetailJson(String analyticsDetailJson) {
        this.analyticsDetailJson = analyticsDetailJson;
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
