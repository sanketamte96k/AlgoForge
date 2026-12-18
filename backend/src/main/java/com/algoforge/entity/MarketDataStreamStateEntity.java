package com.algoforge.entity;

import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.enums.MarketDataChannelType;
import com.algoforge.enums.MarketDataStreamStatus;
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
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.proxy.HibernateProxy;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "market_data_stream_state")
public class MarketDataStreamStateEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @JdbcTypeCode(SqlTypes.BINARY)
    @Column(name = "external_uuid", nullable = false, unique = true, updatable = false, columnDefinition = "BINARY(16)")
    private UUID externalUuid;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "exchange_id", nullable = false, updatable = false)
    private ExchangeEntity exchange;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "instrument_id", nullable = false, updatable = false)
    private InstrumentEntity instrument;

    @Enumerated(EnumType.STRING)
    @Column(
        name = "channel_type",
        nullable = false,
        updatable = false,
        columnDefinition = "ENUM('REST','WEBSOCKET_PUBLIC')"
    )
    private MarketDataChannelType channelType;

    @Column(name = "timeframe_code", nullable = false, updatable = false, length = 16)
    private String timeframeCode = "ALL";

    @Enumerated(EnumType.STRING)
    @Column(
        name = "stream_status",
        nullable = false,
        columnDefinition = "ENUM('DISCONNECTED','CONNECTING','CONNECTED','STALE','DEGRADED','RATE_LIMITED')"
    )
    private MarketDataStreamStatus streamStatus = MarketDataStreamStatus.DISCONNECTED;

    @Column(name = "last_exchange_event_utc")
    private Instant lastExchangeEventUtc;

    @Column(name = "last_ingested_utc")
    private Instant lastIngestedUtc;

    @Column(name = "last_closed_candle_utc")
    private Instant lastClosedCandleUtc;

    @Column(name = "latest_price", precision = 24, scale = 8)
    private BigDecimal latestPrice;

    @Column(name = "latest_mark_price", precision = 24, scale = 8)
    private BigDecimal latestMarkPrice;

    @Column(name = "change_24h_pct", precision = 10, scale = 4)
    private BigDecimal change24hPct;

    @Column(name = "consecutive_failures", nullable = false)
    private Integer consecutiveFailures = 0;

    @Column(name = "last_error_detail", length = 255)
    private String lastErrorDetail;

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
        if (this.timeframeCode == null) {
            this.timeframeCode = "ALL";
        }
        if (this.streamStatus == null) {
            this.streamStatus = MarketDataStreamStatus.DISCONNECTED;
        }
        if (this.consecutiveFailures == null) {
            this.consecutiveFailures = 0;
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

    public MarketDataChannelType getChannelType() {
        return channelType;
    }

    public void setChannelType(MarketDataChannelType channelType) {
        this.channelType = channelType;
    }

    public String getTimeframeCode() {
        return timeframeCode;
    }

    public void setTimeframeCode(String timeframeCode) {
        this.timeframeCode = timeframeCode;
    }

    public MarketDataStreamStatus getStreamStatus() {
        return streamStatus;
    }

    public void setStreamStatus(MarketDataStreamStatus streamStatus) {
        this.streamStatus = streamStatus;
    }

    public Instant getLastExchangeEventUtc() {
        return lastExchangeEventUtc;
    }

    public void setLastExchangeEventUtc(Instant lastExchangeEventUtc) {
        this.lastExchangeEventUtc = lastExchangeEventUtc;
    }

    public Instant getLastIngestedUtc() {
        return lastIngestedUtc;
    }

    public void setLastIngestedUtc(Instant lastIngestedUtc) {
        this.lastIngestedUtc = lastIngestedUtc;
    }

    public Instant getLastClosedCandleUtc() {
        return lastClosedCandleUtc;
    }

    public void setLastClosedCandleUtc(Instant lastClosedCandleUtc) {
        this.lastClosedCandleUtc = lastClosedCandleUtc;
    }

    public BigDecimal getLatestPrice() {
        return latestPrice;
    }

    public void setLatestPrice(BigDecimal latestPrice) {
        this.latestPrice = latestPrice;
    }

    public BigDecimal getLatestMarkPrice() {
        return latestMarkPrice;
    }

    public void setLatestMarkPrice(BigDecimal latestMarkPrice) {
        this.latestMarkPrice = latestMarkPrice;
    }

    public BigDecimal getChange24hPct() {
        return change24hPct;
    }

    public void setChange24hPct(BigDecimal change24hPct) {
        this.change24hPct = change24hPct;
    }

    public Integer getConsecutiveFailures() {
        return consecutiveFailures;
    }

    public void setConsecutiveFailures(Integer consecutiveFailures) {
        this.consecutiveFailures = consecutiveFailures;
    }

    public String getLastErrorDetail() {
        return lastErrorDetail;
    }

    public void setLastErrorDetail(String lastErrorDetail) {
        this.lastErrorDetail = lastErrorDetail;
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
        MarketDataStreamStateEntity that = (MarketDataStreamStateEntity) o;
        return id != null && Objects.equals(id, that.id);
    }

    @Override
    public final int hashCode() {
        return this instanceof HibernateProxy p
            ? p.getHibernateLazyInitializer().getPersistentClass().hashCode()
            : getClass().hashCode();
    }
}
