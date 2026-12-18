package com.algoforge.entity;

import com.algoforge.common.persistence.StrategyTimeframeConverter;
import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.enums.MarketDataGapCause;
import com.algoforge.enums.MarketDataGapStatus;
import com.algoforge.enums.StrategyTimeframe;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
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
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.proxy.HibernateProxy;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "market_data_gaps")
public class MarketDataGapEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @JdbcTypeCode(SqlTypes.BINARY)
    @Column(name = "external_uuid", nullable = false, unique = true, updatable = false, columnDefinition = "BINARY(16)")
    private UUID externalUuid;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "exchange_id", nullable = false)
    private ExchangeEntity exchange;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "instrument_id", nullable = false)
    private InstrumentEntity instrument;

    @Convert(converter = StrategyTimeframeConverter.class)
    @Column(name = "timeframe", nullable = false, columnDefinition = "ENUM('1m','5m','15m','30m','1h','4h','1d')")
    private StrategyTimeframe timeframe;

    @Column(name = "gap_start_utc", nullable = false)
    private Instant gapStartUtc;

    @Column(name = "gap_end_utc", nullable = false)
    private Instant gapEndUtc;

    @Column(name = "missing_bars_count", nullable = false)
    private Integer missingBarsCount;

    @Enumerated(EnumType.STRING)
    @Column(name = "gap_status", nullable = false, columnDefinition = "ENUM('OPEN','BACKFILLING','RESOLVED','UNRECOVERABLE')")
    private MarketDataGapStatus gapStatus = MarketDataGapStatus.OPEN;

    @Enumerated(EnumType.STRING)
    @Column(name = "gap_cause", nullable = false, columnDefinition = "ENUM('UNKNOWN','UPSTREAM_EMPTY','RATE_LIMITED','PARTIAL_FAILURE','MAINTENANCE')")
    private MarketDataGapCause gapCause = MarketDataGapCause.UNKNOWN;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "historical_data_job_id")
    private HistoricalDataJobEntity historicalDataJob;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "repair_job_id")
    private HistoricalDataJobEntity repairJob;

    @Column(name = "detected_at_utc", nullable = false)
    private Instant detectedAtUtc;

    @Column(name = "resolved_at_utc")
    private Instant resolvedAtUtc;

    @Column(name = "detail", length = 255)
    private String detail;

    @Column(name = "created_at_utc", nullable = false, updatable = false)
    private Instant createdAtUtc;

    @Column(name = "updated_at_utc", nullable = false)
    private Instant updatedAtUtc;

    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();
        if (this.externalUuid == null) {
            this.externalUuid = UuidV7Generator.generate();
        }
        if (this.gapStatus == null) {
            this.gapStatus = MarketDataGapStatus.OPEN;
        }
        if (this.gapCause == null) {
            this.gapCause = MarketDataGapCause.UNKNOWN;
        }
        if (this.detectedAtUtc == null) {
            this.detectedAtUtc = now;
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

    public UUID getExternalUuid() {
        return externalUuid;
    }

    public void setExternalUuid(UUID externalUuid) {
        this.externalUuid = externalUuid;
    }

    public ExchangeEntity getExchange() {
        return exchange;
    }

    public void setExchange(ExchangeEntity exchange) {
        this.exchange = exchange;
    }

    public InstrumentEntity getInstrument() {
        return instrument;
    }

    public void setInstrument(InstrumentEntity instrument) {
        this.instrument = instrument;
    }

    public StrategyTimeframe getTimeframe() {
        return timeframe;
    }

    public void setTimeframe(StrategyTimeframe timeframe) {
        this.timeframe = timeframe;
    }

    public Instant getGapStartUtc() {
        return gapStartUtc;
    }

    public void setGapStartUtc(Instant gapStartUtc) {
        this.gapStartUtc = gapStartUtc;
    }

    public Instant getGapEndUtc() {
        return gapEndUtc;
    }

    public void setGapEndUtc(Instant gapEndUtc) {
        this.gapEndUtc = gapEndUtc;
    }

    public Integer getMissingBarsCount() {
        return missingBarsCount;
    }

    public void setMissingBarsCount(Integer missingBarsCount) {
        this.missingBarsCount = missingBarsCount;
    }

    public MarketDataGapStatus getGapStatus() {
        return gapStatus;
    }

    public void setGapStatus(MarketDataGapStatus gapStatus) {
        this.gapStatus = gapStatus;
    }

    public MarketDataGapCause getGapCause() {
        return gapCause;
    }

    public void setGapCause(MarketDataGapCause gapCause) {
        this.gapCause = gapCause;
    }

    public HistoricalDataJobEntity getHistoricalDataJob() {
        return historicalDataJob;
    }

    public void setHistoricalDataJob(HistoricalDataJobEntity historicalDataJob) {
        this.historicalDataJob = historicalDataJob;
    }

    public HistoricalDataJobEntity getRepairJob() {
        return repairJob;
    }

    public void setRepairJob(HistoricalDataJobEntity repairJob) {
        this.repairJob = repairJob;
    }

    public Instant getDetectedAtUtc() {
        return detectedAtUtc;
    }

    public void setDetectedAtUtc(Instant detectedAtUtc) {
        this.detectedAtUtc = detectedAtUtc;
    }

    public Instant getResolvedAtUtc() {
        return resolvedAtUtc;
    }

    public void setResolvedAtUtc(Instant resolvedAtUtc) {
        this.resolvedAtUtc = resolvedAtUtc;
    }

    public String getDetail() {
        return detail;
    }

    public void setDetail(String detail) {
        this.detail = detail;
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
        MarketDataGapEntity that = (MarketDataGapEntity) o;
        return id != null && Objects.equals(id, that.id);
    }

    @Override
    public final int hashCode() {
        return this instanceof HibernateProxy p
            ? p.getHibernateLazyInitializer().getPersistentClass().hashCode()
            : getClass().hashCode();
    }
}
