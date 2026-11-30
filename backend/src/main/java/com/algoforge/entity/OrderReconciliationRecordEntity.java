package com.algoforge.entity;

import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.enums.ReconciliationReason;
import com.algoforge.enums.ReconciliationStatus;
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
@Table(name = "order_reconciliation_records")
public class OrderReconciliationRecordEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @JdbcTypeCode(SqlTypes.BINARY)
    @Column(name = "external_uuid", nullable = false, unique = true, updatable = false, columnDefinition = "BINARY(16)")
    private UUID externalUuid;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false, updatable = false)
    private OrderEntity order;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "exchange_account_id", nullable = false, updatable = false)
    private ExchangeAccountEntity exchangeAccount;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "resolved_by_user_id")
    private UserEntity resolvedByUser;

    @Enumerated(EnumType.STRING)
    @Column(
        name = "reconciliation_reason",
        nullable = false,
        updatable = false,
        columnDefinition = "ENUM('TIMEOUT_UNKNOWN','EXCHANGE_MISMATCH','RESTART_RECOVERY','DUPLICATE_SUSPECTED')"
    )
    private ReconciliationReason reconciliationReason;

    @Enumerated(EnumType.STRING)
    @Column(
        name = "reconciliation_status",
        nullable = false,
        columnDefinition = "ENUM('PENDING','IN_PROGRESS','RESOLVED_FILLED','RESOLVED_PARTIAL','RESOLVED_CANCELLED','ESCALATED')"
    )
    private ReconciliationStatus reconciliationStatus;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "exchange_query_payload", columnDefinition = "JSON")
    private String exchangeQueryPayload;

    @Column(name = "resolution_note", length = 500)
    private String resolutionNote;

    @Column(name = "detected_at_utc", nullable = false, updatable = false)
    private Instant detectedAtUtc;

    @Column(name = "resolved_at_utc")
    private Instant resolvedAtUtc;

    @PrePersist
    protected void onCreate() {
        if (this.externalUuid == null) {
            this.externalUuid = UuidV7Generator.generate();
        }
        if (this.detectedAtUtc == null) {
            this.detectedAtUtc = Instant.now();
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

    public OrderEntity getOrder() {
        return order;
    }

    public void setOrder(OrderEntity order) {
        this.order = order;
    }

    public ExchangeAccountEntity getExchangeAccount() {
        return exchangeAccount;
    }

    public void setExchangeAccount(ExchangeAccountEntity exchangeAccount) {
        this.exchangeAccount = exchangeAccount;
    }

    public UserEntity getResolvedByUser() {
        return resolvedByUser;
    }

    public void setResolvedByUser(UserEntity resolvedByUser) {
        this.resolvedByUser = resolvedByUser;
    }

    public ReconciliationReason getReconciliationReason() {
        return reconciliationReason;
    }

    public void setReconciliationReason(ReconciliationReason reconciliationReason) {
        this.reconciliationReason = reconciliationReason;
    }

    public ReconciliationStatus getReconciliationStatus() {
        return reconciliationStatus;
    }

    public void setReconciliationStatus(ReconciliationStatus reconciliationStatus) {
        this.reconciliationStatus = reconciliationStatus;
    }

    public String getExchangeQueryPayload() {
        return exchangeQueryPayload;
    }

    public void setExchangeQueryPayload(String exchangeQueryPayload) {
        this.exchangeQueryPayload = exchangeQueryPayload;
    }

    public String getResolutionNote() {
        return resolutionNote;
    }

    public void setResolutionNote(String resolutionNote) {
        this.resolutionNote = resolutionNote;
    }

    public Instant getDetectedAtUtc() {
        return detectedAtUtc;
    }

    public void setDetectedAtUtc(Instant detectedAtUtc) {
        this.detectedAtUtc = detectedAtUtc;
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
        OrderReconciliationRecordEntity that = (OrderReconciliationRecordEntity) o;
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
        return "OrderReconciliationRecordEntity{id=" + id + ", reconciliationReason=" + reconciliationReason + ", reconciliationStatus=" + reconciliationStatus + "}";
    }
}
