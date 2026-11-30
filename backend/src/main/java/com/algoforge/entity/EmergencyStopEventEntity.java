package com.algoforge.entity;

import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.enums.EmergencyStopScope;
import com.algoforge.enums.EmergencyStopTriggerSource;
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
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.proxy.HibernateProxy;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "emergency_stop_events")
public class EmergencyStopEventEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @JdbcTypeCode(SqlTypes.BINARY)
    @Column(name = "external_uuid", nullable = false, unique = true, updatable = false, columnDefinition = "BINARY(16)")
    private UUID externalUuid;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "triggered_by_user_id", updatable = false)
    private UserEntity triggeredByUser;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reset_by_user_id")
    private UserEntity resetByUser;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "portfolio_id", updatable = false)
    private PortfolioEntity portfolio;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "risk_event_id", updatable = false)
    private RiskEventEntity riskEvent;

    @Enumerated(EnumType.STRING)
    @Column(
        name = "trigger_source",
        nullable = false,
        updatable = false,
        columnDefinition = "ENUM('MANUAL_OPERATOR','DAILY_LOSS_AUTO','EMERGENCY_LOSS_AUTO','EXCHANGE_DISCONNECT','ANOMALY_BURST')"
    )
    private EmergencyStopTriggerSource triggerSource;

    @Enumerated(EnumType.STRING)
    @Column(
        name = "scope",
        nullable = false,
        updatable = false,
        columnDefinition = "ENUM('GLOBAL','PAPER_ONLY','LIVE_ONLY','PORTFOLIO')"
    )
    private EmergencyStopScope scope;

    @Column(name = "is_active", nullable = false)
    private Boolean isActive = Boolean.TRUE;

    @Column(name = "cancelled_orders_count", nullable = false, updatable = false)
    private Integer cancelledOrdersCount = 0;

    @Column(name = "reason", nullable = false, updatable = false, length = 500)
    private String reason;

    @Column(name = "triggered_at_utc", nullable = false, updatable = false)
    private Instant triggeredAtUtc;

    @Column(name = "reset_at_utc")
    private Instant resetAtUtc;

    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();
        if (this.externalUuid == null) {
            this.externalUuid = UuidV7Generator.generate();
        }
        if (this.isActive == null) {
            this.isActive = Boolean.TRUE;
        }
        if (this.cancelledOrdersCount == null) {
            this.cancelledOrdersCount = 0;
        }
        if (this.triggeredAtUtc == null) {
            this.triggeredAtUtc = now;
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

    public UserEntity getTriggeredByUser() {
        return triggeredByUser;
    }

    public void setTriggeredByUser(UserEntity triggeredByUser) {
        this.triggeredByUser = triggeredByUser;
    }

    public UserEntity getResetByUser() {
        return resetByUser;
    }

    public void setResetByUser(UserEntity resetByUser) {
        this.resetByUser = resetByUser;
    }

    public PortfolioEntity getPortfolio() {
        return portfolio;
    }

    public void setPortfolio(PortfolioEntity portfolio) {
        this.portfolio = portfolio;
    }

    public RiskEventEntity getRiskEvent() {
        return riskEvent;
    }

    public void setRiskEvent(RiskEventEntity riskEvent) {
        this.riskEvent = riskEvent;
    }

    public EmergencyStopTriggerSource getTriggerSource() {
        return triggerSource;
    }

    public void setTriggerSource(EmergencyStopTriggerSource triggerSource) {
        this.triggerSource = triggerSource;
    }

    public EmergencyStopScope getScope() {
        return scope;
    }

    public void setScope(EmergencyStopScope scope) {
        this.scope = scope;
    }

    public Boolean getIsActive() {
        return isActive;
    }

    public void setIsActive(Boolean isActive) {
        this.isActive = isActive;
    }

    public Integer getCancelledOrdersCount() {
        return cancelledOrdersCount;
    }

    public void setCancelledOrdersCount(Integer cancelledOrdersCount) {
        this.cancelledOrdersCount = cancelledOrdersCount;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public Instant getTriggeredAtUtc() {
        return triggeredAtUtc;
    }

    public void setTriggeredAtUtc(Instant triggeredAtUtc) {
        this.triggeredAtUtc = triggeredAtUtc;
    }

    public Instant getResetAtUtc() {
        return resetAtUtc;
    }

    public void setResetAtUtc(Instant resetAtUtc) {
        this.resetAtUtc = resetAtUtc;
    }

    @Override
    public final boolean equals(Object o) {
        if (this == o) return true;
        if (o == null) return false;
        Class<?> oClass = o instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : o.getClass();
        Class<?> thisClass = this instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : this.getClass();
        if (thisClass != oClass) return false;
        EmergencyStopEventEntity that = (EmergencyStopEventEntity) o;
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
        return "EmergencyStopEventEntity{id=" + id + ", triggerSource=" + triggerSource + ", scope=" + scope + ", isActive=" + isActive + "}";
    }
}
