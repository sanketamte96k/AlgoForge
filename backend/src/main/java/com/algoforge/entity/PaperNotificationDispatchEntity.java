package com.algoforge.entity;

import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.enums.OperationalAlertSeverity;
import com.algoforge.enums.OperationalDispatchStatus;
import com.algoforge.enums.OperationalNotificationChannel;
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
@Table(name = "paper_notification_dispatches")
public class PaperNotificationDispatchEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @JdbcTypeCode(SqlTypes.BINARY)
    @Column(name = "external_uuid", nullable = false, unique = true, updatable = false, columnDefinition = "BINARY(16)")
    private UUID externalUuid;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "notification_id", nullable = false, updatable = false)
    private NotificationEntity notification;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    private UserEntity user;

    @Enumerated(EnumType.STRING)
    @Column(name = "channel", nullable = false, updatable = false, columnDefinition = "ENUM('IN_APP','EMAIL','BROWSER')")
    private OperationalNotificationChannel channel;

    @Enumerated(EnumType.STRING)
    @Column(name = "severity", nullable = false, updatable = false, columnDefinition = "ENUM('INFO','WARNING','HIGH','CRITICAL')")
    private OperationalAlertSeverity severity;

    @Enumerated(EnumType.STRING)
    @Column(name = "dispatch_status", nullable = false, columnDefinition = "ENUM('PENDING','DELIVERED','SKIPPED_OPT_OUT','FAILED')")
    private OperationalDispatchStatus dispatchStatus;

    @Column(name = "idempotency_key", nullable = false, unique = true, updatable = false, length = 160)
    private String idempotencyKey;

    @Column(name = "correlation_id", nullable = false, updatable = false, length = 64)
    private String correlationId;

    @Column(name = "recipient_target", length = 160)
    private String recipientTarget;

    @Column(name = "detail", length = 255)
    private String detail;

    @Column(name = "dispatched_at_utc", nullable = false)
    private Instant dispatchedAtUtc;

    @PrePersist
    protected void onCreate() {
        if (externalUuid == null) externalUuid = UuidV7Generator.generate();
        if (dispatchedAtUtc == null) dispatchedAtUtc = Instant.now();
    }

    public Long getId() { return id; }
    public UUID getExternalUuid() { return externalUuid; }
    public void setExternalUuid(UUID externalUuid) { this.externalUuid = externalUuid; }
    public NotificationEntity getNotification() { return notification; }
    public void setNotification(NotificationEntity notification) { this.notification = notification; }
    public UserEntity getUser() { return user; }
    public void setUser(UserEntity user) { this.user = user; }
    public OperationalNotificationChannel getChannel() { return channel; }
    public void setChannel(OperationalNotificationChannel channel) { this.channel = channel; }
    public OperationalAlertSeverity getSeverity() { return severity; }
    public void setSeverity(OperationalAlertSeverity severity) { this.severity = severity; }
    public OperationalDispatchStatus getDispatchStatus() { return dispatchStatus; }
    public void setDispatchStatus(OperationalDispatchStatus dispatchStatus) { this.dispatchStatus = dispatchStatus; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public void setIdempotencyKey(String idempotencyKey) { this.idempotencyKey = idempotencyKey; }
    public String getCorrelationId() { return correlationId; }
    public void setCorrelationId(String correlationId) { this.correlationId = correlationId; }
    public String getRecipientTarget() { return recipientTarget; }
    public void setRecipientTarget(String recipientTarget) { this.recipientTarget = recipientTarget; }
    public String getDetail() { return detail; }
    public void setDetail(String detail) { this.detail = detail; }
    public Instant getDispatchedAtUtc() { return dispatchedAtUtc; }
    public void setDispatchedAtUtc(Instant dispatchedAtUtc) { this.dispatchedAtUtc = dispatchedAtUtc; }

    @Override
    public final boolean equals(Object o) {
        if (this == o) return true;
        if (o == null) return false;
        Class<?> oClass = o instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : o.getClass();
        Class<?> thisClass = this instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : this.getClass();
        if (thisClass != oClass) return false;
        PaperNotificationDispatchEntity that = (PaperNotificationDispatchEntity) o;
        return id != null && Objects.equals(id, that.id);
    }

    @Override
    public final int hashCode() {
        return this instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass().hashCode() : getClass().hashCode();
    }
}
