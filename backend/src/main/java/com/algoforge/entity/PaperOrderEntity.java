package com.algoforge.entity;

import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.enums.OrderIntent;
import com.algoforge.enums.OrderStatus;
import com.algoforge.enums.OrderType;
import com.algoforge.enums.TradeSide;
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
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.proxy.HibernateProxy;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "paper_orders")
public class PaperOrderEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @JdbcTypeCode(SqlTypes.BINARY)
    @Column(name = "external_uuid", nullable = false, unique = true, updatable = false, columnDefinition = "BINARY(16)")
    private UUID externalUuid;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "paper_trading_session_id", nullable = false, updatable = false)
    private PaperTradingSessionEntity paperTradingSession;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "signal_id", updatable = false)
    private SignalEntity signal;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "paper_position_id")
    private PaperPositionEntity paperPosition;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "instrument_id", nullable = false, updatable = false)
    private InstrumentEntity instrument;

    @Column(name = "client_order_id", nullable = false, unique = true, updatable = false, length = 64)
    private String clientOrderId;

    @Column(name = "idempotency_key", nullable = false, unique = true, updatable = false, length = 128)
    private String idempotencyKey;

    @Column(name = "correlation_id", nullable = false, updatable = false, length = 64)
    private String correlationId;

    @Enumerated(EnumType.STRING)
    @Column(name = "direction", nullable = false, updatable = false, columnDefinition = "ENUM('LONG','SHORT')")
    private TradeSide direction;

    @Enumerated(EnumType.STRING)
    @Column(name = "intent", nullable = false, updatable = false, columnDefinition = "ENUM('ENTRY','EXIT','PROTECTIVE_STOP')")
    private OrderIntent intent;

    @Enumerated(EnumType.STRING)
    @Column(
        name = "order_type",
        nullable = false,
        updatable = false,
        columnDefinition = "ENUM('MARKET','LIMIT','STOP_LIMIT','STOP_MARKET')"
    )
    private OrderType orderType;

    @Column(name = "quantity", nullable = false, updatable = false, precision = 28, scale = 12)
    private BigDecimal quantity;

    @Column(name = "filled_quantity", nullable = false, precision = 28, scale = 12)
    private BigDecimal filledQuantity = BigDecimal.ZERO;

    @Column(name = "remaining_quantity", nullable = false, precision = 28, scale = 12)
    private BigDecimal remainingQuantity;

    @Column(name = "requested_price", nullable = false, updatable = false, precision = 24, scale = 8)
    private BigDecimal requestedPrice;

    @Column(name = "simulated_avg_fill_price", precision = 24, scale = 8)
    private BigDecimal simulatedAvgFillPrice;

    @Enumerated(EnumType.STRING)
    @Column(
        name = "status",
        nullable = false,
        columnDefinition = "ENUM('CREATED','SUBMITTED','ACKNOWLEDGED','PARTIALLY_FILLED','FILLED','REJECTED','CANCELLED','EXPIRED')"
    )
    private OrderStatus status;

    @Column(name = "rejection_reason", length = 255)
    private String rejectionReason;

    @Version
    @Column(name = "version", nullable = false)
    private Long version = 0L;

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
        if (this.filledQuantity == null) {
            this.filledQuantity = BigDecimal.ZERO;
        }
        if (this.version == null) {
            this.version = 0L;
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

    public PaperTradingSessionEntity getPaperTradingSession() {
        return paperTradingSession;
    }

    public void setPaperTradingSession(PaperTradingSessionEntity paperTradingSession) {
        this.paperTradingSession = paperTradingSession;
    }

    public SignalEntity getSignal() {
        return signal;
    }

    public void setSignal(SignalEntity signal) {
        this.signal = signal;
    }

    public PaperPositionEntity getPaperPosition() {
        return paperPosition;
    }

    public void setPaperPosition(PaperPositionEntity paperPosition) {
        this.paperPosition = paperPosition;
    }

    public InstrumentEntity getInstrument() {
        return instrument;
    }

    public void setInstrument(InstrumentEntity instrument) {
        this.instrument = instrument;
    }

    public String getClientOrderId() {
        return clientOrderId;
    }

    public void setClientOrderId(String clientOrderId) {
        this.clientOrderId = clientOrderId;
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

    public TradeSide getDirection() {
        return direction;
    }

    public void setDirection(TradeSide direction) {
        this.direction = direction;
    }

    public OrderIntent getIntent() {
        return intent;
    }

    public void setIntent(OrderIntent intent) {
        this.intent = intent;
    }

    public OrderType getOrderType() {
        return orderType;
    }

    public void setOrderType(OrderType orderType) {
        this.orderType = orderType;
    }

    public BigDecimal getQuantity() {
        return quantity;
    }

    public void setQuantity(BigDecimal quantity) {
        this.quantity = quantity;
    }

    public BigDecimal getFilledQuantity() {
        return filledQuantity;
    }

    public void setFilledQuantity(BigDecimal filledQuantity) {
        this.filledQuantity = filledQuantity;
    }

    public BigDecimal getRemainingQuantity() {
        return remainingQuantity;
    }

    public void setRemainingQuantity(BigDecimal remainingQuantity) {
        this.remainingQuantity = remainingQuantity;
    }

    public BigDecimal getRequestedPrice() {
        return requestedPrice;
    }

    public void setRequestedPrice(BigDecimal requestedPrice) {
        this.requestedPrice = requestedPrice;
    }

    public BigDecimal getSimulatedAvgFillPrice() {
        return simulatedAvgFillPrice;
    }

    public void setSimulatedAvgFillPrice(BigDecimal simulatedAvgFillPrice) {
        this.simulatedAvgFillPrice = simulatedAvgFillPrice;
    }

    public OrderStatus getStatus() {
        return status;
    }

    public void setStatus(OrderStatus status) {
        this.status = status;
    }

    public String getRejectionReason() {
        return rejectionReason;
    }

    public void setRejectionReason(String rejectionReason) {
        this.rejectionReason = rejectionReason;
    }

    public Long getVersion() {
        return version;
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
        PaperOrderEntity that = (PaperOrderEntity) o;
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
        return "PaperOrderEntity{id=" + id + ", clientOrderId='" + clientOrderId + "', status=" + status + ", orderType=" + orderType + "}";
    }
}
