package com.algoforge.entity;

import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.enums.PaperFeedHealthStatus;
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
@Table(name = "paper_market_data_health")
public class PaperMarketDataHealthEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @JdbcTypeCode(SqlTypes.BINARY)
    @Column(name = "external_uuid", nullable = false, unique = true, updatable = false, columnDefinition = "BINARY(16)")
    private UUID externalUuid;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "instrument_id", nullable = false, unique = true, updatable = false)
    private InstrumentEntity instrument;

    @Column(name = "instrument_symbol", nullable = false, length = 32)
    private String instrumentSymbol;

    @Enumerated(EnumType.STRING)
    @Column(name = "health_status", nullable = false, columnDefinition = "ENUM('UNKNOWN','HEALTHY','STALE','OUTAGE','INVALID')")
    private PaperFeedHealthStatus healthStatus = PaperFeedHealthStatus.UNKNOWN;

    @Column(name = "last_exchange_event_utc")
    private Instant lastExchangeEventUtc;

    @Column(name = "last_ingested_utc")
    private Instant lastIngestedUtc;

    @Column(name = "last_observation_delay_ms")
    private Long lastObservationDelayMs;

    @Column(name = "latest_bid", precision = 24, scale = 8)
    private BigDecimal latestBid;

    @Column(name = "latest_ask", precision = 24, scale = 8)
    private BigDecimal latestAsk;

    @Column(name = "latest_mark", precision = 24, scale = 8)
    private BigDecimal latestMark;

    @Column(name = "missing_count", nullable = false)
    private Integer missingCount = 0;

    @Column(name = "duplicate_count", nullable = false)
    private Integer duplicateCount = 0;

    @Column(name = "invalid_count", nullable = false)
    private Integer invalidCount = 0;

    @Column(name = "out_of_order_count", nullable = false)
    private Integer outOfOrderCount = 0;

    @Column(name = "outage_count", nullable = false)
    private Integer outageCount = 0;

    @Column(name = "last_outage_utc")
    private Instant lastOutageUtc;

    @Column(name = "last_recovered_utc")
    private Instant lastRecoveredUtc;

    @Column(name = "last_error_detail", length = 500)
    private String lastErrorDetail;

    @Column(name = "created_at_utc", nullable = false, updatable = false)
    private Instant createdAtUtc;

    @Column(name = "updated_at_utc", nullable = false)
    private Instant updatedAtUtc;

    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();
        if (externalUuid == null) externalUuid = UuidV7Generator.generate();
        if (healthStatus == null) healthStatus = PaperFeedHealthStatus.UNKNOWN;
        if (missingCount == null) missingCount = 0;
        if (duplicateCount == null) duplicateCount = 0;
        if (invalidCount == null) invalidCount = 0;
        if (outOfOrderCount == null) outOfOrderCount = 0;
        if (outageCount == null) outageCount = 0;
        if (createdAtUtc == null) createdAtUtc = now;
        updatedAtUtc = now;
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAtUtc = Instant.now();
    }

    public Long getId() { return id; }
    public UUID getExternalUuid() { return externalUuid; }
    public void setExternalUuid(UUID externalUuid) { this.externalUuid = externalUuid; }
    public InstrumentEntity getInstrument() { return instrument; }
    public void setInstrument(InstrumentEntity instrument) { this.instrument = instrument; }
    public String getInstrumentSymbol() { return instrumentSymbol; }
    public void setInstrumentSymbol(String instrumentSymbol) { this.instrumentSymbol = instrumentSymbol; }
    public PaperFeedHealthStatus getHealthStatus() { return healthStatus; }
    public void setHealthStatus(PaperFeedHealthStatus healthStatus) { this.healthStatus = healthStatus; }
    public Instant getLastExchangeEventUtc() { return lastExchangeEventUtc; }
    public void setLastExchangeEventUtc(Instant lastExchangeEventUtc) { this.lastExchangeEventUtc = lastExchangeEventUtc; }
    public Instant getLastIngestedUtc() { return lastIngestedUtc; }
    public void setLastIngestedUtc(Instant lastIngestedUtc) { this.lastIngestedUtc = lastIngestedUtc; }
    public Long getLastObservationDelayMs() { return lastObservationDelayMs; }
    public void setLastObservationDelayMs(Long lastObservationDelayMs) { this.lastObservationDelayMs = lastObservationDelayMs; }
    public BigDecimal getLatestBid() { return latestBid; }
    public void setLatestBid(BigDecimal latestBid) { this.latestBid = latestBid; }
    public BigDecimal getLatestAsk() { return latestAsk; }
    public void setLatestAsk(BigDecimal latestAsk) { this.latestAsk = latestAsk; }
    public BigDecimal getLatestMark() { return latestMark; }
    public void setLatestMark(BigDecimal latestMark) { this.latestMark = latestMark; }
    public Integer getMissingCount() { return missingCount; }
    public void setMissingCount(Integer missingCount) { this.missingCount = missingCount; }
    public Integer getDuplicateCount() { return duplicateCount; }
    public void setDuplicateCount(Integer duplicateCount) { this.duplicateCount = duplicateCount; }
    public Integer getInvalidCount() { return invalidCount; }
    public void setInvalidCount(Integer invalidCount) { this.invalidCount = invalidCount; }
    public Integer getOutOfOrderCount() { return outOfOrderCount; }
    public void setOutOfOrderCount(Integer outOfOrderCount) { this.outOfOrderCount = outOfOrderCount; }
    public Integer getOutageCount() { return outageCount; }
    public void setOutageCount(Integer outageCount) { this.outageCount = outageCount; }
    public Instant getLastOutageUtc() { return lastOutageUtc; }
    public void setLastOutageUtc(Instant lastOutageUtc) { this.lastOutageUtc = lastOutageUtc; }
    public Instant getLastRecoveredUtc() { return lastRecoveredUtc; }
    public void setLastRecoveredUtc(Instant lastRecoveredUtc) { this.lastRecoveredUtc = lastRecoveredUtc; }
    public String getLastErrorDetail() { return lastErrorDetail; }
    public void setLastErrorDetail(String lastErrorDetail) { this.lastErrorDetail = lastErrorDetail; }
    public Instant getCreatedAtUtc() { return createdAtUtc; }
    public Instant getUpdatedAtUtc() { return updatedAtUtc; }

    @Override
    public final boolean equals(Object o) {
        if (this == o) return true;
        if (o == null) return false;
        Class<?> oClass = o instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : o.getClass();
        Class<?> thisClass = this instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : this.getClass();
        if (thisClass != oClass) return false;
        PaperMarketDataHealthEntity that = (PaperMarketDataHealthEntity) o;
        return id != null && Objects.equals(id, that.id);
    }

    @Override
    public final int hashCode() {
        return this instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass().hashCode() : getClass().hashCode();
    }
}
