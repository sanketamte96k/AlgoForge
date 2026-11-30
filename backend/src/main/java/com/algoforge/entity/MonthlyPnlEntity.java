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
import java.util.Objects;
import org.hibernate.proxy.HibernateProxy;

@Entity
@Table(
    name = "monthly_pnl",
    uniqueConstraints = @UniqueConstraint(
        name = "uq_mpnl_port_ym_curr",
        columnNames = {"portfolio_id", "pnl_year", "pnl_month", "settlement_currency"}
    )
)
public class MonthlyPnlEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "portfolio_id", nullable = false, updatable = false)
    private PortfolioEntity portfolio;

    @Column(name = "pnl_year", nullable = false, updatable = false, columnDefinition = "SMALLINT UNSIGNED")
    private Short pnlYear;

    @Column(name = "pnl_month", nullable = false, updatable = false, columnDefinition = "TINYINT UNSIGNED")
    private Byte pnlMonth;

    @Column(name = "settlement_currency", nullable = false, updatable = false, length = 16)
    private String settlementCurrency;

    @Column(name = "realized_gross_pnl", nullable = false, precision = 24, scale = 8)
    private BigDecimal realizedGrossPnl;

    @Column(name = "unrealized_gross_delta", nullable = false, precision = 24, scale = 8)
    private BigDecimal unrealizedGrossDelta;

    @Column(name = "total_posted_fees", nullable = false, precision = 24, scale = 8)
    private BigDecimal totalPostedFees;

    @Column(name = "total_posted_funding_signed", nullable = false, precision = 24, scale = 8)
    private BigDecimal totalPostedFundingSigned;

    @Column(name = "monthly_net_pnl", nullable = false, precision = 24, scale = 8)
    private BigDecimal monthlyNetPnl;

    @Column(name = "trading_days", nullable = false)
    private Integer tradingDays;

    @Column(name = "profitable_days", nullable = false)
    private Integer profitableDays;

    @Column(name = "losing_days", nullable = false)
    private Integer losingDays;

    @Column(name = "breakeven_days", nullable = false)
    private Integer breakevenDays;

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

    public PortfolioEntity getPortfolio() {
        return portfolio;
    }

    public void setPortfolio(PortfolioEntity portfolio) {
        this.portfolio = portfolio;
    }

    public Short getPnlYear() {
        return pnlYear;
    }

    public void setPnlYear(Short pnlYear) {
        this.pnlYear = pnlYear;
    }

    public Byte getPnlMonth() {
        return pnlMonth;
    }

    public void setPnlMonth(Byte pnlMonth) {
        this.pnlMonth = pnlMonth;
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

    public BigDecimal getTotalPostedFees() {
        return totalPostedFees;
    }

    public void setTotalPostedFees(BigDecimal totalPostedFees) {
        this.totalPostedFees = totalPostedFees;
    }

    public BigDecimal getTotalPostedFundingSigned() {
        return totalPostedFundingSigned;
    }

    public void setTotalPostedFundingSigned(BigDecimal totalPostedFundingSigned) {
        this.totalPostedFundingSigned = totalPostedFundingSigned;
    }

    public BigDecimal getMonthlyNetPnl() {
        return monthlyNetPnl;
    }

    public void setMonthlyNetPnl(BigDecimal monthlyNetPnl) {
        this.monthlyNetPnl = monthlyNetPnl;
    }

    public Integer getTradingDays() {
        return tradingDays;
    }

    public void setTradingDays(Integer tradingDays) {
        this.tradingDays = tradingDays;
    }

    public Integer getProfitableDays() {
        return profitableDays;
    }

    public void setProfitableDays(Integer profitableDays) {
        this.profitableDays = profitableDays;
    }

    public Integer getLosingDays() {
        return losingDays;
    }

    public void setLosingDays(Integer losingDays) {
        this.losingDays = losingDays;
    }

    public Integer getBreakevenDays() {
        return breakevenDays;
    }

    public void setBreakevenDays(Integer breakevenDays) {
        this.breakevenDays = breakevenDays;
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
        MonthlyPnlEntity that = (MonthlyPnlEntity) o;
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
        return "MonthlyPnlEntity{id=" + id + ", pnlYear=" + pnlYear + ", pnlMonth=" + pnlMonth + ", monthlyNetPnl=" + monthlyNetPnl + "}";
    }
}
