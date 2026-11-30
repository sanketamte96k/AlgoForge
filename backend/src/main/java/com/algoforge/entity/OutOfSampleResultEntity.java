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
@Table(name = "out_of_sample_results")
public class OutOfSampleResultEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "walk_forward_run_id", nullable = false, updatable = false)
    private WalkForwardRunEntity walkForwardRun;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "backtest_run_id")
    private BacktestRunEntity backtestRun;

    @Column(name = "fold_index", nullable = false, updatable = false, columnDefinition = "SMALLINT UNSIGNED")
    private Short foldIndex;

    @Column(name = "oos_start_utc", nullable = false, updatable = false)
    private Instant oosStartUtc;

    @Column(name = "oos_end_utc", nullable = false, updatable = false)
    private Instant oosEndUtc;

    @Column(name = "oos_net_pnl", nullable = false, updatable = false, precision = 24, scale = 8)
    private BigDecimal oosNetPnl;

    @Column(name = "oos_sharpe", nullable = false, updatable = false, precision = 10, scale = 4)
    private BigDecimal oosSharpe;

    @Column(name = "oos_profit_factor", nullable = false, updatable = false, precision = 10, scale = 4)
    private BigDecimal oosProfitFactor;

    @Column(name = "oos_max_drawdown_pct", nullable = false, updatable = false, precision = 10, scale = 4)
    private BigDecimal oosMaxDrawdownPct;

    @Column(name = "oos_trades_count", nullable = false, updatable = false)
    private Integer oosTradesCount;

    @Column(name = "passed_fold", nullable = false, updatable = false)
    private Boolean passedFold;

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

    public WalkForwardRunEntity getWalkForwardRun() {
        return walkForwardRun;
    }

    public void setWalkForwardRun(WalkForwardRunEntity walkForwardRun) {
        this.walkForwardRun = walkForwardRun;
    }

    public BacktestRunEntity getBacktestRun() {
        return backtestRun;
    }

    public void setBacktestRun(BacktestRunEntity backtestRun) {
        this.backtestRun = backtestRun;
    }

    public Short getFoldIndex() {
        return foldIndex;
    }

    public void setFoldIndex(Short foldIndex) {
        this.foldIndex = foldIndex;
    }

    public Instant getOosStartUtc() {
        return oosStartUtc;
    }

    public void setOosStartUtc(Instant oosStartUtc) {
        this.oosStartUtc = oosStartUtc;
    }

    public Instant getOosEndUtc() {
        return oosEndUtc;
    }

    public void setOosEndUtc(Instant oosEndUtc) {
        this.oosEndUtc = oosEndUtc;
    }

    public BigDecimal getOosNetPnl() {
        return oosNetPnl;
    }

    public void setOosNetPnl(BigDecimal oosNetPnl) {
        this.oosNetPnl = oosNetPnl;
    }

    public BigDecimal getOosSharpe() {
        return oosSharpe;
    }

    public void setOosSharpe(BigDecimal oosSharpe) {
        this.oosSharpe = oosSharpe;
    }

    public BigDecimal getOosProfitFactor() {
        return oosProfitFactor;
    }

    public void setOosProfitFactor(BigDecimal oosProfitFactor) {
        this.oosProfitFactor = oosProfitFactor;
    }

    public BigDecimal getOosMaxDrawdownPct() {
        return oosMaxDrawdownPct;
    }

    public void setOosMaxDrawdownPct(BigDecimal oosMaxDrawdownPct) {
        this.oosMaxDrawdownPct = oosMaxDrawdownPct;
    }

    public Integer getOosTradesCount() {
        return oosTradesCount;
    }

    public void setOosTradesCount(Integer oosTradesCount) {
        this.oosTradesCount = oosTradesCount;
    }

    public Boolean getPassedFold() {
        return passedFold;
    }

    public void setPassedFold(Boolean passedFold) {
        this.passedFold = passedFold;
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
        OutOfSampleResultEntity that = (OutOfSampleResultEntity) o;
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
        return "OutOfSampleResultEntity{id=" + id + ", foldIndex=" + foldIndex + ", passedFold=" + passedFold + "}";
    }
}
