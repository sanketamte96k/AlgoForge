package com.algoforge.entity;

import com.algoforge.common.persistence.StrategyTimeframeConverter;
import com.algoforge.enums.CandleQualityFlag;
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
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import org.hibernate.proxy.HibernateProxy;

@Entity
@Table(name = "historical_candles")
public class HistoricalCandleEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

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
    @JoinColumn(name = "historical_data_job_id")
    private HistoricalDataJobEntity historicalDataJob;

    @Convert(converter = StrategyTimeframeConverter.class)
    @Column(name = "timeframe", nullable = false, columnDefinition = "ENUM('1m','5m','15m','30m','1h','4h','1d')")
    private StrategyTimeframe timeframe;

    @Column(name = "open_time_utc", nullable = false)
    private Instant openTimeUtc;

    @Column(name = "close_time_utc", nullable = false)
    private Instant closeTimeUtc;

    @Column(name = "open_price", nullable = false, precision = 24, scale = 8)
    private BigDecimal openPrice;

    @Column(name = "high_price", nullable = false, precision = 24, scale = 8)
    private BigDecimal highPrice;

    @Column(name = "low_price", nullable = false, precision = 24, scale = 8)
    private BigDecimal lowPrice;

    @Column(name = "close_price", nullable = false, precision = 24, scale = 8)
    private BigDecimal closePrice;

    @Column(name = "volume", nullable = false, precision = 28, scale = 12)
    private BigDecimal volume;

    @Column(name = "is_closed", nullable = false)
    private Boolean isClosed = Boolean.TRUE;

    @Enumerated(EnumType.STRING)
    @Column(name = "quality_flag", nullable = false, columnDefinition = "ENUM('CLEAN','INTERPOLATED_DISABLED_GAP','SUSPECT')")
    private CandleQualityFlag qualityFlag = CandleQualityFlag.CLEAN;

    @Column(name = "archived_in_parquet", nullable = false)
    private Boolean archivedInParquet = Boolean.FALSE;

    @Column(name = "created_at_utc", nullable = false, updatable = false)
    private Instant createdAtUtc;

    @Column(name = "updated_at_utc", nullable = false)
    private Instant updatedAtUtc;

    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();
        if (this.isClosed == null) {
            this.isClosed = Boolean.TRUE;
        }
        if (this.qualityFlag == null) {
            this.qualityFlag = CandleQualityFlag.CLEAN;
        }
        if (this.archivedInParquet == null) {
            this.archivedInParquet = Boolean.FALSE;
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

    public HistoricalDataJobEntity getHistoricalDataJob() {
        return historicalDataJob;
    }

    public void setHistoricalDataJob(HistoricalDataJobEntity historicalDataJob) {
        this.historicalDataJob = historicalDataJob;
    }

    public StrategyTimeframe getTimeframe() {
        return timeframe;
    }

    public void setTimeframe(StrategyTimeframe timeframe) {
        this.timeframe = timeframe;
    }

    public Instant getOpenTimeUtc() {
        return openTimeUtc;
    }

    public void setOpenTimeUtc(Instant openTimeUtc) {
        this.openTimeUtc = openTimeUtc;
    }

    public Instant getCloseTimeUtc() {
        return closeTimeUtc;
    }

    public void setCloseTimeUtc(Instant closeTimeUtc) {
        this.closeTimeUtc = closeTimeUtc;
    }

    public BigDecimal getOpenPrice() {
        return openPrice;
    }

    public void setOpenPrice(BigDecimal openPrice) {
        this.openPrice = openPrice;
    }

    public BigDecimal getHighPrice() {
        return highPrice;
    }

    public void setHighPrice(BigDecimal highPrice) {
        this.highPrice = highPrice;
    }

    public BigDecimal getLowPrice() {
        return lowPrice;
    }

    public void setLowPrice(BigDecimal lowPrice) {
        this.lowPrice = lowPrice;
    }

    public BigDecimal getClosePrice() {
        return closePrice;
    }

    public void setClosePrice(BigDecimal closePrice) {
        this.closePrice = closePrice;
    }

    public BigDecimal getVolume() {
        return volume;
    }

    public void setVolume(BigDecimal volume) {
        this.volume = volume;
    }

    public Boolean getIsClosed() {
        return isClosed;
    }

    public void setIsClosed(Boolean isClosed) {
        this.isClosed = isClosed;
    }

    public CandleQualityFlag getQualityFlag() {
        return qualityFlag;
    }

    public void setQualityFlag(CandleQualityFlag qualityFlag) {
        this.qualityFlag = qualityFlag;
    }

    public Boolean getArchivedInParquet() {
        return archivedInParquet;
    }

    public void setArchivedInParquet(Boolean archivedInParquet) {
        this.archivedInParquet = archivedInParquet;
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
        HistoricalCandleEntity that = (HistoricalCandleEntity) o;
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
        return "HistoricalCandleEntity{id=" + id + ", timeframe=" + timeframe
            + ", openTimeUtc=" + openTimeUtc + ", qualityFlag=" + qualityFlag + "}";
    }
}
