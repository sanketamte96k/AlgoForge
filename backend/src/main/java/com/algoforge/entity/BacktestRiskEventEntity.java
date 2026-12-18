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
@Table(name = "backtest_risk_events")
public class BacktestRiskEventEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "backtest_run_id", nullable = false, updatable = false)
    private BacktestRunEntity backtestRun;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "instrument_id", updatable = false)
    private InstrumentEntity instrument;

    @Column(name = "event_time_utc", nullable = false, updatable = false)
    private Instant eventTimeUtc;

    @Column(name = "event_type", nullable = false, updatable = false, length = 32)
    private String eventType;

    @Column(name = "reason_code", nullable = false, updatable = false, length = 64)
    private String reasonCode;

    @Column(name = "detail", nullable = false, updatable = false, length = 500)
    private String detail;

    @Column(name = "equity_at_event", nullable = false, updatable = false, precision = 24, scale = 8)
    private BigDecimal equityAtEvent;

    @Column(name = "daily_loss_pct", nullable = false, updatable = false, precision = 10, scale = 4)
    private BigDecimal dailyLossPct;

    @Column(name = "drawdown_pct", nullable = false, updatable = false, precision = 10, scale = 4)
    private BigDecimal drawdownPct;

    @Column(name = "margin_utilization_pct", nullable = false, updatable = false, precision = 10, scale = 4)
    private BigDecimal marginUtilizationPct;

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

    public BacktestRunEntity getBacktestRun() {
        return backtestRun;
    }

    public void setBacktestRun(BacktestRunEntity backtestRun) {
        this.backtestRun = backtestRun;
    }

    public InstrumentEntity getInstrument() {
        return instrument;
    }

    public void setInstrument(InstrumentEntity instrument) {
        this.instrument = instrument;
    }

    public Instant getEventTimeUtc() {
        return eventTimeUtc;
    }

    public void setEventTimeUtc(Instant eventTimeUtc) {
        this.eventTimeUtc = eventTimeUtc;
    }

    public String getEventType() {
        return eventType;
    }

    public void setEventType(String eventType) {
        this.eventType = eventType;
    }

    public String getReasonCode() {
        return reasonCode;
    }

    public void setReasonCode(String reasonCode) {
        this.reasonCode = reasonCode;
    }

    public String getDetail() {
        return detail;
    }

    public void setDetail(String detail) {
        this.detail = detail;
    }

    public BigDecimal getEquityAtEvent() {
        return equityAtEvent;
    }

    public void setEquityAtEvent(BigDecimal equityAtEvent) {
        this.equityAtEvent = equityAtEvent;
    }

    public BigDecimal getDailyLossPct() {
        return dailyLossPct;
    }

    public void setDailyLossPct(BigDecimal dailyLossPct) {
        this.dailyLossPct = dailyLossPct;
    }

    public BigDecimal getDrawdownPct() {
        return drawdownPct;
    }

    public void setDrawdownPct(BigDecimal drawdownPct) {
        this.drawdownPct = drawdownPct;
    }

    public BigDecimal getMarginUtilizationPct() {
        return marginUtilizationPct;
    }

    public void setMarginUtilizationPct(BigDecimal marginUtilizationPct) {
        this.marginUtilizationPct = marginUtilizationPct;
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
        BacktestRiskEventEntity that = (BacktestRiskEventEntity) o;
        return id != null && Objects.equals(id, that.id);
    }

    @Override
    public final int hashCode() {
        return this instanceof HibernateProxy p
            ? p.getHibernateLazyInitializer().getPersistentClass().hashCode()
            : getClass().hashCode();
    }
}
