package com.algoforge.entity;

import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.enums.ProtectiveStopMethod;
import com.algoforge.enums.ProtectiveStopStatus;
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
@Table(name = "protective_stops")
public class ProtectiveStopEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @JdbcTypeCode(SqlTypes.BINARY)
    @Column(name = "external_uuid", nullable = false, unique = true, updatable = false, columnDefinition = "BINARY(16)")
    private UUID externalUuid;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "position_id", nullable = false, updatable = false)
    private PositionEntity position;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "active_stop_order_id")
    private OrderEntity activeStopOrder;

    @Enumerated(EnumType.STRING)
    @Column(
        name = "stop_method",
        nullable = false,
        columnDefinition = "ENUM('FIXED','ATR_MULTIPLE','TRAILING_ATR','BREAK_EVEN_LOCK')"
    )
    private ProtectiveStopMethod stopMethod;

    @Column(name = "trigger_price", nullable = false, precision = 24, scale = 8)
    private BigDecimal triggerPrice;

    @Column(name = "limit_price", precision = 24, scale = 8)
    private BigDecimal limitPrice;

    @Column(name = "desired_quantity", nullable = false, precision = 28, scale = 12)
    private BigDecimal desiredQuantity;

    @Column(name = "protected_quantity", nullable = false, precision = 28, scale = 12)
    private BigDecimal protectedQuantity;

    @Column(name = "reduce_only", nullable = false)
    private Boolean reduceOnly = Boolean.TRUE;

    @Enumerated(EnumType.STRING)
    @Column(
        name = "stop_status",
        nullable = false,
        columnDefinition = "ENUM('PENDING_PLACEMENT','ACTIVE','UPDATING','CANCELLING','TRIGGERED','CANCELLED','SYNC_FAILED','UNPROTECTED_ALERT')"
    )
    private ProtectiveStopStatus stopStatus;

    @Column(name = "trail_offset_value", precision = 24, scale = 8)
    private BigDecimal trailOffsetValue;

    @Column(name = "break_even_armed", nullable = false)
    private Boolean breakEvenArmed = Boolean.FALSE;

    @Column(name = "retry_attempts", nullable = false, columnDefinition = "SMALLINT UNSIGNED")
    private Short retryAttempts = 0;

    @Column(name = "last_sync_error", length = 255)
    private String lastSyncError;

    @Column(name = "last_synced_utc", nullable = false)
    private Instant lastSyncedUtc;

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
        if (this.reduceOnly == null) {
            this.reduceOnly = Boolean.TRUE;
        }
        if (this.breakEvenArmed == null) {
            this.breakEvenArmed = Boolean.FALSE;
        }
        if (this.retryAttempts == null) {
            this.retryAttempts = 0;
        }
        if (this.lastSyncedUtc == null) {
            this.lastSyncedUtc = now;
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

    public PositionEntity getPosition() {
        return position;
    }

    public void setPosition(PositionEntity position) {
        this.position = position;
    }

    public OrderEntity getActiveStopOrder() {
        return activeStopOrder;
    }

    public void setActiveStopOrder(OrderEntity activeStopOrder) {
        this.activeStopOrder = activeStopOrder;
    }

    public ProtectiveStopMethod getStopMethod() {
        return stopMethod;
    }

    public void setStopMethod(ProtectiveStopMethod stopMethod) {
        this.stopMethod = stopMethod;
    }

    public BigDecimal getTriggerPrice() {
        return triggerPrice;
    }

    public void setTriggerPrice(BigDecimal triggerPrice) {
        this.triggerPrice = triggerPrice;
    }

    public BigDecimal getLimitPrice() {
        return limitPrice;
    }

    public void setLimitPrice(BigDecimal limitPrice) {
        this.limitPrice = limitPrice;
    }

    public BigDecimal getDesiredQuantity() {
        return desiredQuantity;
    }

    public void setDesiredQuantity(BigDecimal desiredQuantity) {
        this.desiredQuantity = desiredQuantity;
    }

    public BigDecimal getProtectedQuantity() {
        return protectedQuantity;
    }

    public void setProtectedQuantity(BigDecimal protectedQuantity) {
        this.protectedQuantity = protectedQuantity;
    }

    public Boolean getReduceOnly() {
        return reduceOnly;
    }

    public void setReduceOnly(Boolean reduceOnly) {
        this.reduceOnly = reduceOnly;
    }

    public ProtectiveStopStatus getStopStatus() {
        return stopStatus;
    }

    public void setStopStatus(ProtectiveStopStatus stopStatus) {
        this.stopStatus = stopStatus;
    }

    public BigDecimal getTrailOffsetValue() {
        return trailOffsetValue;
    }

    public void setTrailOffsetValue(BigDecimal trailOffsetValue) {
        this.trailOffsetValue = trailOffsetValue;
    }

    public Boolean getBreakEvenArmed() {
        return breakEvenArmed;
    }

    public void setBreakEvenArmed(Boolean breakEvenArmed) {
        this.breakEvenArmed = breakEvenArmed;
    }

    public Short getRetryAttempts() {
        return retryAttempts;
    }

    public void setRetryAttempts(Short retryAttempts) {
        this.retryAttempts = retryAttempts;
    }

    public String getLastSyncError() {
        return lastSyncError;
    }

    public void setLastSyncError(String lastSyncError) {
        this.lastSyncError = lastSyncError;
    }

    public Instant getLastSyncedUtc() {
        return lastSyncedUtc;
    }

    public void setLastSyncedUtc(Instant lastSyncedUtc) {
        this.lastSyncedUtc = lastSyncedUtc;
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
        ProtectiveStopEntity that = (ProtectiveStopEntity) o;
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
        return "ProtectiveStopEntity{id=" + id + ", stopMethod=" + stopMethod + ", stopStatus=" + stopStatus + ", triggerPrice=" + triggerPrice + "}";
    }
}
