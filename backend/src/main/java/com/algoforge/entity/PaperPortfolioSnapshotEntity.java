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
@Table(name = "paper_portfolio_snapshots")
public class PaperPortfolioSnapshotEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "portfolio_id", nullable = false, updatable = false)
    private PortfolioEntity portfolio;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "paper_trading_session_id", updatable = false)
    private PaperTradingSessionEntity paperTradingSession;

    @Column(name = "reporting_currency", nullable = false, updatable = false, length = 16)
    private String reportingCurrency;

    @Column(name = "virtual_cash_balance", nullable = false, updatable = false, precision = 24, scale = 8)
    private BigDecimal virtualCashBalance;

    @Column(name = "virtual_equity", nullable = false, updatable = false, precision = 24, scale = 8)
    private BigDecimal virtualEquity;

    @Column(name = "used_margin", nullable = false, updatable = false, precision = 24, scale = 8)
    private BigDecimal usedMargin;

    @Column(name = "free_margin", nullable = false, updatable = false, precision = 24, scale = 8)
    private BigDecimal freeMargin;

    @Column(name = "unrealized_gross_pnl", nullable = false, updatable = false, precision = 24, scale = 8)
    private BigDecimal unrealizedGrossPnl;

    @Column(name = "realized_net_pnl_cumulative", nullable = false, updatable = false, precision = 24, scale = 8)
    private BigDecimal realizedNetPnlCumulative;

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

    public PaperTradingSessionEntity getPaperTradingSession() {
        return paperTradingSession;
    }

    public void setPaperTradingSession(PaperTradingSessionEntity paperTradingSession) {
        this.paperTradingSession = paperTradingSession;
    }

    public String getReportingCurrency() {
        return reportingCurrency;
    }

    public void setReportingCurrency(String reportingCurrency) {
        this.reportingCurrency = reportingCurrency;
    }

    public BigDecimal getVirtualCashBalance() {
        return virtualCashBalance;
    }

    public void setVirtualCashBalance(BigDecimal virtualCashBalance) {
        this.virtualCashBalance = virtualCashBalance;
    }

    public BigDecimal getVirtualEquity() {
        return virtualEquity;
    }

    public void setVirtualEquity(BigDecimal virtualEquity) {
        this.virtualEquity = virtualEquity;
    }

    public BigDecimal getUsedMargin() {
        return usedMargin;
    }

    public void setUsedMargin(BigDecimal usedMargin) {
        this.usedMargin = usedMargin;
    }

    public BigDecimal getFreeMargin() {
        return freeMargin;
    }

    public void setFreeMargin(BigDecimal freeMargin) {
        this.freeMargin = freeMargin;
    }

    public BigDecimal getUnrealizedGrossPnl() {
        return unrealizedGrossPnl;
    }

    public void setUnrealizedGrossPnl(BigDecimal unrealizedGrossPnl) {
        this.unrealizedGrossPnl = unrealizedGrossPnl;
    }

    public BigDecimal getRealizedNetPnlCumulative() {
        return realizedNetPnlCumulative;
    }

    public void setRealizedNetPnlCumulative(BigDecimal realizedNetPnlCumulative) {
        this.realizedNetPnlCumulative = realizedNetPnlCumulative;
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
        PaperPortfolioSnapshotEntity that = (PaperPortfolioSnapshotEntity) o;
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
        return "PaperPortfolioSnapshotEntity{id=" + id + ", reportingCurrency='" + reportingCurrency + "', capturedAtUtc=" + capturedAtUtc + "}";
    }
}
