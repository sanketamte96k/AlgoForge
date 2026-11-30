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
@Table(name = "unrealized_pnl_snapshots")
public class UnrealizedPnlSnapshotEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "portfolio_id", nullable = false, updatable = false)
    private PortfolioEntity portfolio;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "instrument_id", nullable = false, updatable = false)
    private InstrumentEntity instrument;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "position_id", updatable = false)
    private PositionEntity position;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "paper_position_id", updatable = false)
    private PaperPositionEntity paperPosition;

    @Column(name = "settlement_currency", nullable = false, updatable = false, length = 16)
    private String settlementCurrency;

    @Column(name = "mark_price", nullable = false, updatable = false, precision = 24, scale = 8)
    private BigDecimal markPrice;

    @Column(name = "unrealized_gross_pnl", nullable = false, updatable = false, precision = 24, scale = 8)
    private BigDecimal unrealizedGrossPnl;

    @Column(name = "posted_fees_and_funding_advisory", nullable = false, updatable = false, precision = 24, scale = 8)
    private BigDecimal postedFeesAndFundingAdvisory = BigDecimal.ZERO;

    @Column(name = "accrued_unposted_funding", nullable = false, updatable = false, precision = 24, scale = 8)
    private BigDecimal accruedUnpostedFunding = BigDecimal.ZERO;

    @Column(name = "unrealized_net_display", nullable = false, updatable = false, precision = 24, scale = 8)
    private BigDecimal unrealizedNetDisplay;

    @Column(name = "captured_at_utc", nullable = false, updatable = false)
    private Instant capturedAtUtc;

    @PrePersist
    protected void onCreate() {
        if (this.postedFeesAndFundingAdvisory == null) {
            this.postedFeesAndFundingAdvisory = BigDecimal.ZERO;
        }
        if (this.accruedUnpostedFunding == null) {
            this.accruedUnpostedFunding = BigDecimal.ZERO;
        }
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

    public InstrumentEntity getInstrument() {
        return instrument;
    }

    public void setInstrument(InstrumentEntity instrument) {
        this.instrument = instrument;
    }

    public PositionEntity getPosition() {
        return position;
    }

    public void setPosition(PositionEntity position) {
        this.position = position;
    }

    public PaperPositionEntity getPaperPosition() {
        return paperPosition;
    }

    public void setPaperPosition(PaperPositionEntity paperPosition) {
        this.paperPosition = paperPosition;
    }

    public String getSettlementCurrency() {
        return settlementCurrency;
    }

    public void setSettlementCurrency(String settlementCurrency) {
        this.settlementCurrency = settlementCurrency;
    }

    public BigDecimal getMarkPrice() {
        return markPrice;
    }

    public void setMarkPrice(BigDecimal markPrice) {
        this.markPrice = markPrice;
    }

    public BigDecimal getUnrealizedGrossPnl() {
        return unrealizedGrossPnl;
    }

    public void setUnrealizedGrossPnl(BigDecimal unrealizedGrossPnl) {
        this.unrealizedGrossPnl = unrealizedGrossPnl;
    }

    public BigDecimal getPostedFeesAndFundingAdvisory() {
        return postedFeesAndFundingAdvisory;
    }

    public void setPostedFeesAndFundingAdvisory(BigDecimal postedFeesAndFundingAdvisory) {
        this.postedFeesAndFundingAdvisory = postedFeesAndFundingAdvisory;
    }

    public BigDecimal getAccruedUnpostedFunding() {
        return accruedUnpostedFunding;
    }

    public void setAccruedUnpostedFunding(BigDecimal accruedUnpostedFunding) {
        this.accruedUnpostedFunding = accruedUnpostedFunding;
    }

    public BigDecimal getUnrealizedNetDisplay() {
        return unrealizedNetDisplay;
    }

    public void setUnrealizedNetDisplay(BigDecimal unrealizedNetDisplay) {
        this.unrealizedNetDisplay = unrealizedNetDisplay;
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
        UnrealizedPnlSnapshotEntity that = (UnrealizedPnlSnapshotEntity) o;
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
        return "UnrealizedPnlSnapshotEntity{id=" + id + ", settlementCurrency='" + settlementCurrency + "', unrealizedGrossPnl=" + unrealizedGrossPnl + "}";
    }
}
