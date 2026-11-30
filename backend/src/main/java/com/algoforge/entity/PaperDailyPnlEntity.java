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
import java.time.LocalDate;
import java.util.Objects;
import org.hibernate.proxy.HibernateProxy;

@Entity
@Table(
    name = "paper_daily_pnl",
    uniqueConstraints = @UniqueConstraint(
        name = "uq_pdp_port_date_curr",
        columnNames = {"portfolio_id", "pnl_date", "settlement_currency"}
    )
)
public class PaperDailyPnlEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "portfolio_id", nullable = false, updatable = false)
    private PortfolioEntity portfolio;

    @Column(name = "pnl_date", nullable = false, updatable = false)
    private LocalDate pnlDate;

    @Column(name = "settlement_currency", nullable = false, updatable = false, length = 16)
    private String settlementCurrency;

    @Column(name = "realized_gross_pnl", nullable = false, precision = 24, scale = 8)
    private BigDecimal realizedGrossPnl;

    @Column(name = "unrealized_gross_delta", nullable = false, precision = 24, scale = 8)
    private BigDecimal unrealizedGrossDelta;

    @Column(name = "posted_trading_fees", nullable = false, precision = 24, scale = 8)
    private BigDecimal postedTradingFees;

    @Column(name = "posted_funding_signed", nullable = false, precision = 24, scale = 8)
    private BigDecimal postedFundingSigned;

    @Column(name = "net_pnl", nullable = false, precision = 24, scale = 8)
    private BigDecimal netPnl;

    @Column(name = "trades_count", nullable = false)
    private Integer tradesCount;

    @Column(name = "winning_trades", nullable = false)
    private Integer winningTrades;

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

    public PortfolioEntity getPortfolio() {
        return portfolio;
    }

    public void setPortfolio(PortfolioEntity portfolio) {
        this.portfolio = portfolio;
    }

    public LocalDate getPnlDate() {
        return pnlDate;
    }

    public void setPnlDate(LocalDate pnlDate) {
        this.pnlDate = pnlDate;
    }

    public String getSettlementCurrency() {
        return settlementCurrency;
    }

    public void setSettlementCurrency(String settlementCurrency) {
        this.settlementCurrency = settlementCurrency;
    }

    public BigDecimal getRealizedGrossPnl() {
        return realizedGrossPnl;
    }

    public void setRealizedGrossPnl(BigDecimal realizedGrossPnl) {
        this.realizedGrossPnl = realizedGrossPnl;
    }

    public BigDecimal getUnrealizedGrossDelta() {
        return unrealizedGrossDelta;
    }

    public void setUnrealizedGrossDelta(BigDecimal unrealizedGrossDelta) {
        this.unrealizedGrossDelta = unrealizedGrossDelta;
    }

    public BigDecimal getPostedTradingFees() {
        return postedTradingFees;
    }

    public void setPostedTradingFees(BigDecimal postedTradingFees) {
        this.postedTradingFees = postedTradingFees;
    }

    public BigDecimal getPostedFundingSigned() {
        return postedFundingSigned;
    }

    public void setPostedFundingSigned(BigDecimal postedFundingSigned) {
        this.postedFundingSigned = postedFundingSigned;
    }

    public BigDecimal getNetPnl() {
        return netPnl;
    }

    public void setNetPnl(BigDecimal netPnl) {
        this.netPnl = netPnl;
    }

    public Integer getTradesCount() {
        return tradesCount;
    }

    public void setTradesCount(Integer tradesCount) {
        this.tradesCount = tradesCount;
    }

    public Integer getWinningTrades() {
        return winningTrades;
    }

    public void setWinningTrades(Integer winningTrades) {
        this.winningTrades = winningTrades;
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
        PaperDailyPnlEntity that = (PaperDailyPnlEntity) o;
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
        return "PaperDailyPnlEntity{id=" + id + ", pnlDate=" + pnlDate + ", settlementCurrency='" + settlementCurrency + "', netPnl=" + netPnl + "}";
    }
}
