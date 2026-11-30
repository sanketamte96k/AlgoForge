package com.algoforge.entity;

import com.algoforge.enums.DailyPnlDayStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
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
    name = "daily_pnl",
    uniqueConstraints = @UniqueConstraint(
        name = "uq_dpnl_port_date_curr",
        columnNames = {"portfolio_id", "pnl_date", "settlement_currency"}
    )
)
public class DailyPnlEntity {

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

    @Column(name = "opening_cash_balance", nullable = false, precision = 24, scale = 8)
    private BigDecimal openingCashBalance;

    @Column(name = "closing_cash_balance", nullable = false, precision = 24, scale = 8)
    private BigDecimal closingCashBalance;

    @Column(name = "opening_equity", nullable = false, precision = 24, scale = 8)
    private BigDecimal openingEquity;

    @Column(name = "closing_equity", nullable = false, precision = 24, scale = 8)
    private BigDecimal closingEquity;

    @Column(name = "realized_gross_pnl", nullable = false, precision = 24, scale = 8)
    private BigDecimal realizedGrossPnl = BigDecimal.ZERO;

    @Column(name = "unrealized_gross_delta", nullable = false, precision = 24, scale = 8)
    private BigDecimal unrealizedGrossDelta = BigDecimal.ZERO;

    @Column(name = "posted_trading_fees", nullable = false, precision = 24, scale = 8)
    private BigDecimal postedTradingFees = BigDecimal.ZERO;

    @Column(name = "posted_funding_signed", nullable = false, precision = 24, scale = 8)
    private BigDecimal postedFundingSigned = BigDecimal.ZERO;

    @Column(name = "net_pnl", nullable = false, precision = 24, scale = 8)
    private BigDecimal netPnl;

    @Column(name = "net_capital_flows", nullable = false, precision = 24, scale = 8)
    private BigDecimal netCapitalFlows = BigDecimal.ZERO;

    @Column(name = "reporting_currency", length = 16)
    private String reportingCurrency;

    @Column(name = "net_pnl_reporting_equiv", precision = 24, scale = 8)
    private BigDecimal netPnlReportingEquiv;

    @Column(name = "trades_count", nullable = false)
    private Integer tradesCount = 0;

    @Column(name = "winning_trades", nullable = false)
    private Integer winningTrades = 0;

    @Column(name = "losing_trades", nullable = false)
    private Integer losingTrades = 0;

    @Enumerated(EnumType.STRING)
    @Column(name = "day_status", nullable = false, columnDefinition = "ENUM('TRADED','NO_TRADES')")
    private DailyPnlDayStatus dayStatus;

    @Column(name = "created_at_utc", nullable = false, updatable = false)
    private Instant createdAtUtc;

    @Column(name = "updated_at_utc", nullable = false)
    private Instant updatedAtUtc;

    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();
        if (this.realizedGrossPnl == null) {
            this.realizedGrossPnl = BigDecimal.ZERO;
        }
        if (this.unrealizedGrossDelta == null) {
            this.unrealizedGrossDelta = BigDecimal.ZERO;
        }
        if (this.postedTradingFees == null) {
            this.postedTradingFees = BigDecimal.ZERO;
        }
        if (this.postedFundingSigned == null) {
            this.postedFundingSigned = BigDecimal.ZERO;
        }
        if (this.netCapitalFlows == null) {
            this.netCapitalFlows = BigDecimal.ZERO;
        }
        if (this.tradesCount == null) {
            this.tradesCount = 0;
        }
        if (this.winningTrades == null) {
            this.winningTrades = 0;
        }
        if (this.losingTrades == null) {
            this.losingTrades = 0;
        }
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

    public BigDecimal getOpeningCashBalance() {
        return openingCashBalance;
    }

    public void setOpeningCashBalance(BigDecimal openingCashBalance) {
        this.openingCashBalance = openingCashBalance;
    }

    public BigDecimal getClosingCashBalance() {
        return closingCashBalance;
    }

    public void setClosingCashBalance(BigDecimal closingCashBalance) {
        this.closingCashBalance = closingCashBalance;
    }

    public BigDecimal getOpeningEquity() {
        return openingEquity;
    }

    public void setOpeningEquity(BigDecimal openingEquity) {
        this.openingEquity = openingEquity;
    }

    public BigDecimal getClosingEquity() {
        return closingEquity;
    }

    public void setClosingEquity(BigDecimal closingEquity) {
        this.closingEquity = closingEquity;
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

    public BigDecimal getNetCapitalFlows() {
        return netCapitalFlows;
    }

    public void setNetCapitalFlows(BigDecimal netCapitalFlows) {
        this.netCapitalFlows = netCapitalFlows;
    }

    public String getReportingCurrency() {
        return reportingCurrency;
    }

    public void setReportingCurrency(String reportingCurrency) {
        this.reportingCurrency = reportingCurrency;
    }

    public BigDecimal getNetPnlReportingEquiv() {
        return netPnlReportingEquiv;
    }

    public void setNetPnlReportingEquiv(BigDecimal netPnlReportingEquiv) {
        this.netPnlReportingEquiv = netPnlReportingEquiv;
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

    public Integer getLosingTrades() {
        return losingTrades;
    }

    public void setLosingTrades(Integer losingTrades) {
        this.losingTrades = losingTrades;
    }

    public DailyPnlDayStatus getDayStatus() {
        return dayStatus;
    }

    public void setDayStatus(DailyPnlDayStatus dayStatus) {
        this.dayStatus = dayStatus;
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
        DailyPnlEntity that = (DailyPnlEntity) o;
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
        return "DailyPnlEntity{id=" + id + ", pnlDate=" + pnlDate + ", settlementCurrency='" + settlementCurrency + "', netPnl=" + netPnl + "}";
    }
}
