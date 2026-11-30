package com.algoforge.entity;

import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.enums.SecurityEventOutcome;
import com.algoforge.enums.SecurityEventSeverity;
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
@Table(name = "security_events")
public class SecurityEventEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @JdbcTypeCode(SqlTypes.BINARY)
    @Column(name = "external_uuid", nullable = false, unique = true, updatable = false, columnDefinition = "BINARY(16)")
    private UUID externalUuid;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", updatable = false)
    private UserEntity user;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_session_id", updatable = false)
    private UserSessionEntity userSession;

    @Column(name = "security_event_type", nullable = false, updatable = false, length = 64)
    private String securityEventType;

    @Enumerated(EnumType.STRING)
    @Column(name = "severity", nullable = false, updatable = false, columnDefinition = "ENUM('INFO','WARNING','CRITICAL')")
    private SecurityEventSeverity severity;

    @Enumerated(EnumType.STRING)
    @Column(name = "outcome", nullable = false, updatable = false, columnDefinition = "ENUM('SUCCESS','FAILURE','BLOCKED')")
    private SecurityEventOutcome outcome;

    @Column(name = "source_ip", nullable = false, updatable = false, length = 45)
    private String sourceIp;

    @Column(name = "detail", nullable = false, updatable = false, length = 500)
    private String detail;

    @Column(name = "occurred_at_utc", nullable = false, updatable = false)
    private Instant occurredAtUtc;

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

    public UserEntity getUser() {
        return user;
    }

    public void setUser(UserEntity user) {
        this.user = user;
    }

    public UserSessionEntity getUserSession() {
        return userSession;
    }

    public void setUserSession(UserSessionEntity userSession) {
        this.userSession = userSession;
    }

    public String getSecurityEventType() {
        return securityEventType;
    }

    public void setSecurityEventType(String securityEventType) {
        this.securityEventType = securityEventType;
    }

    public SecurityEventSeverity getSeverity() {
        return severity;
    }

    public void setSeverity(SecurityEventSeverity severity) {
        this.severity = severity;
    }

    public SecurityEventOutcome getOutcome() {
        return outcome;
    }

    public void setOutcome(SecurityEventOutcome outcome) {
        this.outcome = outcome;
    }

    public String getSourceIp() {
        return sourceIp;
    }

    public void setSourceIp(String sourceIp) {
        this.sourceIp = sourceIp;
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

    @Override
    public final boolean equals(Object o) {
        if (this == o) return true;
        if (o == null) return false;
        Class<?> oClass = o instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : o.getClass();
        Class<?> thisClass = this instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : this.getClass();
        if (thisClass != oClass) return false;
        SecurityEventEntity that = (SecurityEventEntity) o;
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
        return "SecurityEventEntity{id=" + id + ", securityEventType='" + securityEventType + "', severity=" + severity + ", outcome=" + outcome + "}";
    }
}
