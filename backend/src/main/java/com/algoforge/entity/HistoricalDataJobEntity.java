package com.algoforge.entity;

import com.algoforge.common.persistence.StrategyTimeframeConverter;
import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.enums.DataQualityStatus;
import com.algoforge.enums.HistoricalDataJobStatus;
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
@Table(name = "historical_data_jobs")
public class HistoricalDataJobEntity {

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

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "market_data_source_id", nullable = false)
    private MarketDataSourceEntity marketDataSource;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "triggered_by")
    private UserEntity triggeredBy;

    @Convert(converter = StrategyTimeframeConverter.class)
    @Column(name = "timeframe", nullable = false, columnDefinition = "ENUM('1m','5m','15m','30m','1h','4h','1d')")
    private StrategyTimeframe timeframe;

    @Column(name = "range_start_utc", nullable = false)
    private Instant rangeStartUtc;

    @Column(name = "range_end_utc", nullable = false)
    private Instant rangeEndUtc;

    @Column(name = "last_checkpoint_utc")
    private Instant lastCheckpointUtc;

    @Column(name = "available_range_start_utc")
    private Instant availableRangeStartUtc;

    @Column(name = "available_range_end_utc")
    private Instant availableRangeEndUtc;

    @Column(name = "candles_fetched", nullable = false)
    private Integer candlesFetched = 0;

    @Column(name = "candles_inserted", nullable = false)
    private Integer candlesInserted = 0;

    @Column(name = "duplicate_candles_skipped", nullable = false)
    private Integer duplicateCandlesSkipped = 0;

    @Column(name = "invalid_candles_rejected", nullable = false)
    private Integer invalidCandlesRejected = 0;

    @Column(name = "gap_count", nullable = false)
    private Integer gapCount = 0;

    @Column(name = "retry_count", nullable = false)
    private Integer retryCount = 0;

    @Enumerated(EnumType.STRING)
    @Column(name = "data_quality_status", nullable = false, columnDefinition = "ENUM('VERIFIED','GAPS_DETECTED','STALE','FAILED')")
    private DataQualityStatus dataQualityStatus;

    @Column(name = "parquet_archive_uri", length = 512)
    private String parquetArchiveUri;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "parquet_sha256", length = 64, columnDefinition = "CHAR(64)")
    private String parquetSha256;

    @Enumerated(EnumType.STRING)
    @Column(
        name = "job_status",
        nullable = false,
        columnDefinition = "ENUM('CREATED','QUEUED','RUNNING','PAUSED','COMPLETED','COMPLETED_WITH_GAPS','FAILED','CANCELLED')"
    )
    private HistoricalDataJobStatus jobStatus;

    @Column(name = "started_at_utc")
    private Instant startedAtUtc;

    @Column(name = "completed_at_utc")
    private Instant completedAtUtc;

    @Column(name = "failure_reason", length = 500)
    private String failureReason;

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
        if (this.candlesFetched == null) {
            this.candlesFetched = 0;
        }
        if (this.candlesInserted == null) {
            this.candlesInserted = 0;
        }
        if (this.duplicateCandlesSkipped == null) {
            this.duplicateCandlesSkipped = 0;
        }
        if (this.invalidCandlesRejected == null) {
            this.invalidCandlesRejected = 0;
        }
        if (this.gapCount == null) {
            this.gapCount = 0;
        }
        if (this.retryCount == null) {
            this.retryCount = 0;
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

    public MarketDataSourceEntity getMarketDataSource() {
        return marketDataSource;
    }

    public void setMarketDataSource(MarketDataSourceEntity marketDataSource) {
        this.marketDataSource = marketDataSource;
    }

    public UserEntity getTriggeredBy() {
        return triggeredBy;
    }

    public void setTriggeredBy(UserEntity triggeredBy) {
        this.triggeredBy = triggeredBy;
    }

    public StrategyTimeframe getTimeframe() {
        return timeframe;
    }

    public void setTimeframe(StrategyTimeframe timeframe) {
        this.timeframe = timeframe;
    }

    public Instant getRangeStartUtc() {
        return rangeStartUtc;
    }

    public void setRangeStartUtc(Instant rangeStartUtc) {
        this.rangeStartUtc = rangeStartUtc;
    }

    public Instant getRangeEndUtc() {
        return rangeEndUtc;
    }

    public void setRangeEndUtc(Instant rangeEndUtc) {
        this.rangeEndUtc = rangeEndUtc;
    }

    public Instant getLastCheckpointUtc() {
        return lastCheckpointUtc;
    }

    public void setLastCheckpointUtc(Instant lastCheckpointUtc) {
        this.lastCheckpointUtc = lastCheckpointUtc;
    }

    public Instant getAvailableRangeStartUtc() {
        return availableRangeStartUtc;
    }

    public void setAvailableRangeStartUtc(Instant availableRangeStartUtc) {
        this.availableRangeStartUtc = availableRangeStartUtc;
    }

    public Instant getAvailableRangeEndUtc() {
        return availableRangeEndUtc;
    }

    public void setAvailableRangeEndUtc(Instant availableRangeEndUtc) {
        this.availableRangeEndUtc = availableRangeEndUtc;
    }

    public Integer getCandlesFetched() {
        return candlesFetched;
    }

    public void setCandlesFetched(Integer candlesFetched) {
        this.candlesFetched = candlesFetched;
    }

    public Integer getCandlesInserted() {
        return candlesInserted;
    }

    public void setCandlesInserted(Integer candlesInserted) {
        this.candlesInserted = candlesInserted;
    }

    public Integer getDuplicateCandlesSkipped() {
        return duplicateCandlesSkipped;
    }

    public void setDuplicateCandlesSkipped(Integer duplicateCandlesSkipped) {
        this.duplicateCandlesSkipped = duplicateCandlesSkipped;
    }

    public Integer getInvalidCandlesRejected() {
        return invalidCandlesRejected;
    }

    public void setInvalidCandlesRejected(Integer invalidCandlesRejected) {
        this.invalidCandlesRejected = invalidCandlesRejected;
    }

    public Integer getGapCount() {
        return gapCount;
    }

    public void setGapCount(Integer gapCount) {
        this.gapCount = gapCount;
    }

    public Integer getRetryCount() {
        return retryCount;
    }

    public void setRetryCount(Integer retryCount) {
        this.retryCount = retryCount;
    }

    public DataQualityStatus getDataQualityStatus() {
        return dataQualityStatus;
    }

    public void setDataQualityStatus(DataQualityStatus dataQualityStatus) {
        this.dataQualityStatus = dataQualityStatus;
    }

    public String getParquetArchiveUri() {
        return parquetArchiveUri;
    }

    public void setParquetArchiveUri(String parquetArchiveUri) {
        this.parquetArchiveUri = parquetArchiveUri;
    }

    public String getParquetSha256() {
        return parquetSha256;
    }

    public void setParquetSha256(String parquetSha256) {
        this.parquetSha256 = parquetSha256;
    }

    public HistoricalDataJobStatus getJobStatus() {
        return jobStatus;
    }

    public void setJobStatus(HistoricalDataJobStatus jobStatus) {
        this.jobStatus = jobStatus;
    }

    public Instant getStartedAtUtc() {
        return startedAtUtc;
    }

    public void setStartedAtUtc(Instant startedAtUtc) {
        this.startedAtUtc = startedAtUtc;
    }

    public Instant getCompletedAtUtc() {
        return completedAtUtc;
    }

    public void setCompletedAtUtc(Instant completedAtUtc) {
        this.completedAtUtc = completedAtUtc;
    }

    public String getFailureReason() {
        return failureReason;
    }

    public void setFailureReason(String failureReason) {
        this.failureReason = failureReason;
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
        HistoricalDataJobEntity that = (HistoricalDataJobEntity) o;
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
        return "HistoricalDataJobEntity{id=" + id + ", timeframe=" + timeframe
            + ", dataQualityStatus=" + dataQualityStatus + ", jobStatus=" + jobStatus + "}";
    }
}
