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
@Table(name = "leverage_history")
public class LeverageHistoryEntity {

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

    @Column(name = "configured_max_leverage", nullable = false, updatable = false, precision = 10, scale = 4)
    private BigDecimal configuredMaxLeverage;

    @Column(name = "realized_volatility_pct", nullable = false, updatable = false, precision = 10, scale = 4)
    private BigDecimal realizedVolatilityPct;

    @Column(name = "applied_leverage", nullable = false, updatable = false, precision = 10, scale = 4)
    private BigDecimal appliedLeverage;

    @Column(name = "rationale", nullable = false, updatable = false, length = 255)
    private String rationale;

    @Column(name = "recorded_at_utc", nullable = false, updatable = false)
    private Instant recordedAtUtc;

    @PrePersist
    protected void onCreate() {
        if (this.recordedAtUtc == null) {
            this.recordedAtUtc = Instant.now();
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

    public BigDecimal getConfiguredMaxLeverage() {
        return configuredMaxLeverage;
    }

    public void setConfiguredMaxLeverage(BigDecimal configuredMaxLeverage) {
        this.configuredMaxLeverage = configuredMaxLeverage;
    }

    public BigDecimal getRealizedVolatilityPct() {
        return realizedVolatilityPct;
    }

    public void setRealizedVolatilityPct(BigDecimal realizedVolatilityPct) {
        this.realizedVolatilityPct = realizedVolatilityPct;
    }

    public BigDecimal getAppliedLeverage() {
        return appliedLeverage;
    }

    public void setAppliedLeverage(BigDecimal appliedLeverage) {
        this.appliedLeverage = appliedLeverage;
    }

    public String getRationale() {
        return rationale;
    }

    public void setRationale(String rationale) {
        this.rationale = rationale;
    }

    public Instant getRecordedAtUtc() {
        return recordedAtUtc;
    }

    public void setRecordedAtUtc(Instant recordedAtUtc) {
        this.recordedAtUtc = recordedAtUtc;
    }

    @Override
    public final boolean equals(Object o) {
        if (this == o) return true;
        if (o == null) return false;
        Class<?> oClass = o instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : o.getClass();
        Class<?> thisClass = this instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : this.getClass();
        if (thisClass != oClass) return false;
        LeverageHistoryEntity that = (LeverageHistoryEntity) o;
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
        return "LeverageHistoryEntity{id=" + id + ", appliedLeverage=" + appliedLeverage + ", recordedAtUtc=" + recordedAtUtc + "}";
    }
}
