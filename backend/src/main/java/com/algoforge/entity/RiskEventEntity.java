package com.algoforge.entity;

import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.enums.RiskEventCategory;
import com.algoforge.enums.RiskEventSeverity;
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
@Table(name = "risk_events")
public class RiskEventEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @JdbcTypeCode(SqlTypes.BINARY)
    @Column(name = "external_uuid", nullable = false, unique = true, updatable = false, columnDefinition = "BINARY(16)")
    private UUID externalUuid;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "risk_configuration_id", nullable = false, updatable = false)
    private RiskConfigurationEntity riskConfiguration;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "portfolio_id", updatable = false)
    private PortfolioEntity portfolio;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "order_id", updatable = false)
    private OrderEntity order;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "position_id", updatable = false)
    private PositionEntity position;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "paper_order_id", updatable = false)
    private PaperOrderEntity paperOrder;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "acknowledged_by_user_id")
    private UserEntity acknowledgedByUser;

    @Enumerated(EnumType.STRING)
    @Column(
        name = "event_category",
        nullable = false,
        updatable = false,
        columnDefinition = "ENUM('PRE_TRADE_REJECTION','DAILY_LOSS_LIMIT','EMERGENCY_DRAWDOWN','MARGIN_WARNING','CORRELATION_CAP','DUPLICATE_GUARD','DISCONNECT_HALT')"
    )
    private RiskEventCategory eventCategory;

    @Enumerated(EnumType.STRING)
    @Column(name = "severity", nullable = false, updatable = false, columnDefinition = "ENUM('INFO','WARNING','CRITICAL')")
    private RiskEventSeverity severity;

    @Column(name = "action_taken", nullable = false, updatable = false, length = 120)
    private String actionTaken;

    @Column(name = "correlation_id", nullable = false, updatable = false, length = 64)
    private String correlationId;

    @Column(name = "detail", nullable = false, updatable = false, length = 500)
    private String detail;

    @Column(name = "occurred_at_utc", nullable = false, updatable = false)
    private Instant occurredAtUtc;

    @Column(name = "resolved_at_utc")
    private Instant resolvedAtUtc;

    @PrePersist
    protected void onCreate() {
        if (this.externalUuid == null) {
            this.externalUuid = UuidV7Generator.generate();
        }
        if (this.occurredAtUtc == null) {
            this.occurredAtUtc = Instant.now();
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

    public RiskConfigurationEntity getRiskConfiguration() {
        return riskConfiguration;
    }

    public void setRiskConfiguration(RiskConfigurationEntity riskConfiguration) {
        this.riskConfiguration = riskConfiguration;
    }

    public PortfolioEntity getPortfolio() {
        return portfolio;
    }

    public void setPortfolio(PortfolioEntity portfolio) {
        this.portfolio = portfolio;
    }

    public OrderEntity getOrder() {
        return order;
    }

    public void setOrder(OrderEntity order) {
        this.order = order;
    }

    public PositionEntity getPosition() {
        return position;
    }

    public void setPosition(PositionEntity position) {
        this.position = position;
    }

    public PaperOrderEntity getPaperOrder() {
        return paperOrder;
    }

    public void setPaperOrder(PaperOrderEntity paperOrder) {
        this.paperOrder = paperOrder;
    }

    public UserEntity getAcknowledgedByUser() {
        return acknowledgedByUser;
    }

    public void setAcknowledgedByUser(UserEntity acknowledgedByUser) {
        this.acknowledgedByUser = acknowledgedByUser;
    }

    public RiskEventCategory getEventCategory() {
        return eventCategory;
    }

    public void setEventCategory(RiskEventCategory eventCategory) {
        this.eventCategory = eventCategory;
    }

    public RiskEventSeverity getSeverity() {
        return severity;
    }

    public void setSeverity(RiskEventSeverity severity) {
        this.severity = severity;
    }

    public String getActionTaken() {
        return actionTaken;
    }

    public void setActionTaken(String actionTaken) {
        this.actionTaken = actionTaken;
    }

    public String getCorrelationId() {
        return correlationId;
    }

    public void setCorrelationId(String correlationId) {
        this.correlationId = correlationId;
    }

    public String getDetail() {
        return detail;
    }

    public void setDetail(String detail) {
        this.detail = detail;
    }

    public Instant getOccurredAtUtc() {
        return occurredAtUtc;
    }

    public void setOccurredAtUtc(Instant occurredAtUtc) {
        this.occurredAtUtc = occurredAtUtc;
    }

    public Instant getResolvedAtUtc() {
        return resolvedAtUtc;
    }

    public void setResolvedAtUtc(Instant resolvedAtUtc) {
        this.resolvedAtUtc = resolvedAtUtc;
    }

    @Override
    public final boolean equals(Object o) {
        if (this == o) return true;
        if (o == null) return false;
        Class<?> oClass = o instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : o.getClass();
        Class<?> thisClass = this instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : this.getClass();
        if (thisClass != oClass) return false;
        RiskEventEntity that = (RiskEventEntity) o;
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
        return "RiskEventEntity{id=" + id + ", eventCategory=" + eventCategory + ", severity=" + severity + "}";
    }
}
