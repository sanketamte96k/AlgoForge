package com.algoforge.entity;

import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.enums.PaperEmergencyCloseStatus;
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
@Table(name = "paper_emergency_close_executions")
public class PaperEmergencyCloseExecutionEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @JdbcTypeCode(SqlTypes.BINARY)
    @Column(name = "external_uuid", nullable = false, unique = true, updatable = false, columnDefinition = "BINARY(16)")
    private UUID externalUuid;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "portfolio_id", nullable = false, updatable = false)
    private PortfolioEntity portfolio;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "emergency_stop_event_id")
    private EmergencyStopEventEntity emergencyStopEvent;

    @Enumerated(EnumType.STRING)
    @Column(
        name = "execution_status",
        nullable = false,
        columnDefinition = "ENUM('IN_PROGRESS','COMPLETED','PARTIAL_FAILURE','FAILED')"
    )
    private PaperEmergencyCloseStatus executionStatus;

    @Column(name = "cancelled_orders_count", nullable = false)
    private Integer cancelledOrdersCount = 0;

    @Column(name = "released_reservations_count", nullable = false)
    private Integer releasedReservationsCount = 0;

    @Column(name = "closed_positions_count", nullable = false)
    private Integer closedPositionsCount = 0;

    @Column(name = "halted_sessions_count", nullable = false)
    private Integer haltedSessionsCount = 0;

    @Column(name = "failed_operations_count", nullable = false)
    private Integer failedOperationsCount = 0;

    @Column(name = "unresolved_orders_count", nullable = false)
    private Integer unresolvedOrdersCount = 0;

    @Column(name = "unresolved_positions_count", nullable = false)
    private Integer unresolvedPositionsCount = 0;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "failure_details_json", columnDefinition = "JSON")
    private String failureDetailsJson;

    @Column(name = "correlation_id", nullable = false, updatable = false, length = 64)
    private String correlationId;

    @Column(name = "started_at_utc", nullable = false, updatable = false)
    private Instant startedAtUtc;

    @Column(name = "completed_at_utc")
    private Instant completedAtUtc;

    @Column(name = "updated_at_utc", nullable = false)
    private Instant updatedAtUtc;

    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();
        if (externalUuid == null) externalUuid = UuidV7Generator.generate();
        if (startedAtUtc == null) startedAtUtc = now;
        if (updatedAtUtc == null) updatedAtUtc = now;
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAtUtc = Instant.now();
    }

    public Long getId() { return id; }
    public UUID getExternalUuid() { return externalUuid; }
    public void setExternalUuid(UUID externalUuid) { this.externalUuid = externalUuid; }
    public PortfolioEntity getPortfolio() { return portfolio; }
    public void setPortfolio(PortfolioEntity portfolio) { this.portfolio = portfolio; }
    public EmergencyStopEventEntity getEmergencyStopEvent() { return emergencyStopEvent; }
    public void setEmergencyStopEvent(EmergencyStopEventEntity emergencyStopEvent) { this.emergencyStopEvent = emergencyStopEvent; }
    public PaperEmergencyCloseStatus getExecutionStatus() { return executionStatus; }
    public void setExecutionStatus(PaperEmergencyCloseStatus executionStatus) { this.executionStatus = executionStatus; }
    public Integer getCancelledOrdersCount() { return cancelledOrdersCount; }
    public void setCancelledOrdersCount(Integer cancelledOrdersCount) { this.cancelledOrdersCount = cancelledOrdersCount; }
    public Integer getReleasedReservationsCount() { return releasedReservationsCount; }
    public void setReleasedReservationsCount(Integer releasedReservationsCount) { this.releasedReservationsCount = releasedReservationsCount; }
    public Integer getClosedPositionsCount() { return closedPositionsCount; }
    public void setClosedPositionsCount(Integer closedPositionsCount) { this.closedPositionsCount = closedPositionsCount; }
    public Integer getHaltedSessionsCount() { return haltedSessionsCount; }
    public void setHaltedSessionsCount(Integer haltedSessionsCount) { this.haltedSessionsCount = haltedSessionsCount; }
    public Integer getFailedOperationsCount() { return failedOperationsCount; }
    public void setFailedOperationsCount(Integer failedOperationsCount) { this.failedOperationsCount = failedOperationsCount; }
    public Integer getUnresolvedOrdersCount() { return unresolvedOrdersCount; }
    public void setUnresolvedOrdersCount(Integer unresolvedOrdersCount) { this.unresolvedOrdersCount = unresolvedOrdersCount; }
    public Integer getUnresolvedPositionsCount() { return unresolvedPositionsCount; }
    public void setUnresolvedPositionsCount(Integer unresolvedPositionsCount) { this.unresolvedPositionsCount = unresolvedPositionsCount; }
    public String getFailureDetailsJson() { return failureDetailsJson; }
    public void setFailureDetailsJson(String failureDetailsJson) { this.failureDetailsJson = failureDetailsJson; }
    public String getCorrelationId() { return correlationId; }
    public void setCorrelationId(String correlationId) { this.correlationId = correlationId; }
    public Instant getStartedAtUtc() { return startedAtUtc; }
    public void setStartedAtUtc(Instant startedAtUtc) { this.startedAtUtc = startedAtUtc; }
    public Instant getCompletedAtUtc() { return completedAtUtc; }
    public void setCompletedAtUtc(Instant completedAtUtc) { this.completedAtUtc = completedAtUtc; }
    public Instant getUpdatedAtUtc() { return updatedAtUtc; }
    public void setUpdatedAtUtc(Instant updatedAtUtc) { this.updatedAtUtc = updatedAtUtc; }

    @Override
    public final boolean equals(Object o) {
        if (this == o) return true;
        if (o == null) return false;
        Class<?> oClass = o instanceof HibernateProxy ? ((HibernateProxy) o).getHibernateLazyInitializer().getPersistentClass() : o.getClass();
        Class<?> thisClass = this instanceof HibernateProxy ? ((HibernateProxy) this).getHibernateLazyInitializer().getPersistentClass() : getClass();
        if (thisClass != oClass) return false;
        PaperEmergencyCloseExecutionEntity that = (PaperEmergencyCloseExecutionEntity) o;
        return getId() != null && Objects.equals(getId(), that.getId());
    }

    @Override
    public final int hashCode() {
        return getClass().hashCode();
    }
}
