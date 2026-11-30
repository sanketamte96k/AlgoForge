package com.algoforge.entity;

import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.enums.AsyncJobStatus;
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
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.proxy.HibernateProxy;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "research_experiments")
public class ResearchExperimentEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @JdbcTypeCode(SqlTypes.BINARY)
    @Column(name = "external_uuid", nullable = false, unique = true, updatable = false, columnDefinition = "BINARY(16)")
    private UUID externalUuid;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private UserEntity user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "instrument_id", nullable = false)
    private InstrumentEntity instrument;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "market_data_source_id", nullable = false)
    private MarketDataSourceEntity marketDataSource;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "strategy_version_id")
    private StrategyVersionEntity strategyVersion;

    @Column(name = "title", nullable = false, length = 140)
    private String title;

    @Column(name = "timeframe", nullable = false, length = 16)
    private String timeframe;

    @Column(name = "date_from_utc", nullable = false)
    private Instant dateFromUtc;

    @Column(name = "date_to_utc", nullable = false)
    private Instant dateToUtc;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "feature_config_json", nullable = false, columnDefinition = "JSON")
    private String featureConfigJson;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "result_summary_json", columnDefinition = "JSON")
    private String resultSummaryJson;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, columnDefinition = "ENUM('QUEUED','RUNNING','COMPLETED','FAILED')")
    private AsyncJobStatus status;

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

    public UserEntity getUser() {
        return user;
    }

    public void setUser(UserEntity user) {
        this.user = user;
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

    public StrategyVersionEntity getStrategyVersion() {
        return strategyVersion;
    }

    public void setStrategyVersion(StrategyVersionEntity strategyVersion) {
        this.strategyVersion = strategyVersion;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getTimeframe() {
        return timeframe;
    }

    public void setTimeframe(String timeframe) {
        this.timeframe = timeframe;
    }

    public Instant getDateFromUtc() {
        return dateFromUtc;
    }

    public void setDateFromUtc(Instant dateFromUtc) {
        this.dateFromUtc = dateFromUtc;
    }

    public Instant getDateToUtc() {
        return dateToUtc;
    }

    public void setDateToUtc(Instant dateToUtc) {
        this.dateToUtc = dateToUtc;
    }

    public String getFeatureConfigJson() {
        return featureConfigJson;
    }

    public void setFeatureConfigJson(String featureConfigJson) {
        this.featureConfigJson = featureConfigJson;
    }

    public String getResultSummaryJson() {
        return resultSummaryJson;
    }

    public void setResultSummaryJson(String resultSummaryJson) {
        this.resultSummaryJson = resultSummaryJson;
    }

    public AsyncJobStatus getStatus() {
        return status;
    }

    public void setStatus(AsyncJobStatus status) {
        this.status = status;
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
        ResearchExperimentEntity that = (ResearchExperimentEntity) o;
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
        return "ResearchExperimentEntity{id=" + id + ", title='" + title + "', status=" + status + "}";
    }
}
