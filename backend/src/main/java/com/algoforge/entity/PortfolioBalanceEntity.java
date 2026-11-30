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
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import org.hibernate.proxy.HibernateProxy;

@Entity
@Table(
    name = "portfolio_balances",
    uniqueConstraints = @UniqueConstraint(name = "uq_pb_port_curr", columnNames = {"portfolio_id", "currency"})
)
public class PortfolioBalanceEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "portfolio_id", nullable = false, updatable = false)
    private PortfolioEntity portfolio;

    @Column(name = "currency", nullable = false, updatable = false, length = 16)
    private String currency;

    @Column(name = "cash_balance", nullable = false, precision = 24, scale = 8)
    private BigDecimal cashBalance;

    @Column(name = "locked_margin", nullable = false, precision = 24, scale = 8)
    private BigDecimal lockedMargin;

    @Column(name = "available_balance", nullable = false, precision = 24, scale = 8)
    private BigDecimal availableBalance;

    @Column(name = "realized_net_pnl_cumulative", nullable = false, precision = 24, scale = 8)
    private BigDecimal realizedNetPnlCumulative = BigDecimal.ZERO;

    @Column(name = "unrealized_gross_pnl_current", nullable = false, precision = 24, scale = 8)
    private BigDecimal unrealizedGrossPnlCurrent = BigDecimal.ZERO;

    @Column(name = "total_equity_currency", nullable = false, precision = 24, scale = 8)
    private BigDecimal totalEquityCurrency;

    @Column(name = "last_reconciled_tx_id")
    private Long lastReconciledTxId;

    @Version
    @Column(name = "version", nullable = false)
    private Long version = 0L;

    @Column(name = "created_at_utc", nullable = false, updatable = false)
    private Instant createdAtUtc;

    @Column(name = "updated_at_utc", nullable = false)
    private Instant updatedAtUtc;

    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();
        if (this.realizedNetPnlCumulative == null) {
            this.realizedNetPnlCumulative = BigDecimal.ZERO;
        }
        if (this.unrealizedGrossPnlCurrent == null) {
            this.unrealizedGrossPnlCurrent = BigDecimal.ZERO;
        }
        if (this.version == null) {
            this.version = 0L;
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

    public String getCurrency() {
        return currency;
    }

    public void setCurrency(String currency) {
        this.currency = currency;
    }

    public BigDecimal getCashBalance() {
        return cashBalance;
    }

    public void setCashBalance(BigDecimal cashBalance) {
        this.cashBalance = cashBalance;
    }

    public BigDecimal getLockedMargin() {
        return lockedMargin;
    }

    public void setLockedMargin(BigDecimal lockedMargin) {
        this.lockedMargin = lockedMargin;
    }

    public BigDecimal getAvailableBalance() {
        return availableBalance;
    }

    public void setAvailableBalance(BigDecimal availableBalance) {
        this.availableBalance = availableBalance;
    }

    public BigDecimal getRealizedNetPnlCumulative() {
        return realizedNetPnlCumulative;
    }

    public void setRealizedNetPnlCumulative(BigDecimal realizedNetPnlCumulative) {
        this.realizedNetPnlCumulative = realizedNetPnlCumulative;
    }

    public BigDecimal getUnrealizedGrossPnlCurrent() {
        return unrealizedGrossPnlCurrent;
    }

    public void setUnrealizedGrossPnlCurrent(BigDecimal unrealizedGrossPnlCurrent) {
        this.unrealizedGrossPnlCurrent = unrealizedGrossPnlCurrent;
    }

    public BigDecimal getTotalEquityCurrency() {
        return totalEquityCurrency;
    }

    public void setTotalEquityCurrency(BigDecimal totalEquityCurrency) {
        this.totalEquityCurrency = totalEquityCurrency;
    }

    public Long getLastReconciledTxId() {
        return lastReconciledTxId;
    }

    public void setLastReconciledTxId(Long lastReconciledTxId) {
        this.lastReconciledTxId = lastReconciledTxId;
    }

    public Long getVersion() {
        return version;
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
        PortfolioBalanceEntity that = (PortfolioBalanceEntity) o;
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
        return "PortfolioBalanceEntity{id=" + id + ", currency='" + currency + "', totalEquityCurrency=" + totalEquityCurrency + "}";
    }
}
