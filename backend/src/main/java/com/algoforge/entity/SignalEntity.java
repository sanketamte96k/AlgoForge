package com.algoforge.entity;

import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.enums.SignalIntent;
import com.algoforge.enums.SignalProcessingStatus;
import com.algoforge.enums.TradeSide;
import com.algoforge.enums.TradingMode;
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
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.proxy.HibernateProxy;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "signals")
public class SignalEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @JdbcTypeCode(SqlTypes.BINARY)
    @Column(name = "external_uuid", nullable = false, unique = true, updatable = false, columnDefinition = "BINARY(16)")
    private UUID externalUuid;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "strategy_version_id", nullable = false, updatable = false)
    private StrategyVersionEntity strategyVersion;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "instrument_id", nullable = false, updatable = false)
    private InstrumentEntity instrument;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "risk_configuration_id", updatable = false)
    private RiskConfigurationEntity riskConfiguration;

    @Enumerated(EnumType.STRING)
    @Column(name = "target_mode", nullable = false, updatable = false, columnDefinition = "ENUM('PAPER','LIVE')")
    private TradingMode targetMode;

    @Enumerated(EnumType.STRING)
    @Column(name = "direction", nullable = false, updatable = false, columnDefinition = "ENUM('LONG','SHORT')")
    private TradeSide direction;

    @Enumerated(EnumType.STRING)
    @Column(name = "intent", nullable = false, updatable = false, columnDefinition = "ENUM('ENTRY','EXIT')")
    private SignalIntent intent;

    @Column(name = "timeframe", nullable = false, updatable = false, length = 16)
    private String timeframe;

    @Column(name = "bar_close_time_utc", nullable = false, updatable = false)
    private Instant barCloseTimeUtc;

    @Column(name = "reference_price", nullable = false, updatable = false, precision = 24, scale = 8)
    private BigDecimal referencePrice;

    @Column(name = "suggested_stop_price", updatable = false, precision = 24, scale = 8)
    private BigDecimal suggestedStopPrice;

    @Column(name = "idempotency_key", nullable = false, unique = true, updatable = false, length = 128)
    private String idempotencyKey;

    @Column(name = "correlation_id", nullable = false, updatable = false, length = 64)
    private String correlationId;

    @Enumerated(EnumType.STRING)
    @Column(
        name = "processing_status",
        nullable = false,
        columnDefinition = "ENUM('RECEIVED','APPROVED','REJECTED','DUPLICATE_IGNORED')"
    )
    private SignalProcessingStatus processingStatus;

    @Column(name = "created_at_utc", nullable = false, updatable = false)
    private Instant createdAtUtc;

    @PrePersist
    protected void onCreate() {
        if (this.externalUuid == null) {
            this.externalUuid = UuidV7Generator.generate();
        }
        if (this.createdAtUtc == null) {
            this.createdAtUtc = Instant.now();
        }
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

    public StrategyVersionEntity getStrategyVersion() {
        return strategyVersion;
    }

    public void setStrategyVersion(StrategyVersionEntity strategyVersion) {
        this.strategyVersion = strategyVersion;
    }

    public InstrumentEntity getInstrument() {
        return instrument;
    }

    public void setInstrument(InstrumentEntity instrument) {
        this.instrument = instrument;
    }

    public RiskConfigurationEntity getRiskConfiguration() {
        return riskConfiguration;
    }

    public void setRiskConfiguration(RiskConfigurationEntity riskConfiguration) {
        this.riskConfiguration = riskConfiguration;
    }

    public TradingMode getTargetMode() {
        return targetMode;
    }

    public void setTargetMode(TradingMode targetMode) {
        this.targetMode = targetMode;
    }

    public TradeSide getDirection() {
        return direction;
    }

    public void setDirection(TradeSide direction) {
        this.direction = direction;
    }

    public SignalIntent getIntent() {
        return intent;
    }

    public void setIntent(SignalIntent intent) {
        this.intent = intent;
    }

    public String getTimeframe() {
        return timeframe;
    }

    public void setTimeframe(String timeframe) {
        this.timeframe = timeframe;
    }

    public Instant getBarCloseTimeUtc() {
        return barCloseTimeUtc;
    }

    public void setBarCloseTimeUtc(Instant barCloseTimeUtc) {
        this.barCloseTimeUtc = barCloseTimeUtc;
    }

    public BigDecimal getReferencePrice() {
        return referencePrice;
    }

    public void setReferencePrice(BigDecimal referencePrice) {
        this.referencePrice = referencePrice;
    }

    public BigDecimal getSuggestedStopPrice() {
        return suggestedStopPrice;
    }

    public void setSuggestedStopPrice(BigDecimal suggestedStopPrice) {
        this.suggestedStopPrice = suggestedStopPrice;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public void setIdempotencyKey(String idempotencyKey) {
        this.idempotencyKey = idempotencyKey;
    }

    public String getCorrelationId() {
        return correlationId;
    }

    public void setCorrelationId(String correlationId) {
        this.correlationId = correlationId;
    }

    public SignalProcessingStatus getProcessingStatus() {
        return processingStatus;
    }

    public void setProcessingStatus(SignalProcessingStatus processingStatus) {
        this.processingStatus = processingStatus;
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
        SignalEntity that = (SignalEntity) o;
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
        return "SignalEntity{id=" + id + ", targetMode=" + targetMode + ", direction=" + direction + ", intent=" + intent + ", processingStatus=" + processingStatus + "}";
    }
}
