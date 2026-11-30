package com.algoforge.entity;

import com.algoforge.enums.NotificationCategory;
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
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import java.util.Objects;
import org.hibernate.proxy.HibernateProxy;

@Entity
@Table(
    name = "notification_preferences",
    uniqueConstraints = @UniqueConstraint(name = "uq_np_user_source", columnNames = {"user_id", "event_source"})
)
public class NotificationPreferenceEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    private UserEntity user;

    @Column(name = "event_source", nullable = false, updatable = false, length = 64)
    private String eventSource;

    @Column(name = "in_app_enabled", nullable = false)
    private Boolean inAppEnabled = Boolean.TRUE;

    @Column(name = "websocket_toast_enabled", nullable = false)
    private Boolean websocketToastEnabled = Boolean.TRUE;

    @Enumerated(EnumType.STRING)
    @Column(name = "min_severity", nullable = false, columnDefinition = "ENUM('CRITICAL','WARNING','INFORMATIONAL')")
    private NotificationCategory minSeverity = NotificationCategory.INFORMATIONAL;

    @Column(name = "mute_until_utc")
    private Instant muteUntilUtc;

    @Column(name = "created_at_utc", nullable = false, updatable = false)
    private Instant createdAtUtc;

    @Column(name = "updated_at_utc", nullable = false)
    private Instant updatedAtUtc;

    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();
        if (this.inAppEnabled == null) {
            this.inAppEnabled = Boolean.TRUE;
        }
        if (this.websocketToastEnabled == null) {
            this.websocketToastEnabled = Boolean.TRUE;
        }
        if (this.minSeverity == null) {
            this.minSeverity = NotificationCategory.INFORMATIONAL;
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

    public UserEntity getUser() {
        return user;
    }

    public void setUser(UserEntity user) {
        this.user = user;
    }

    public String getEventSource() {
        return eventSource;
    }

    public void setEventSource(String eventSource) {
        this.eventSource = eventSource;
    }

    public Boolean getInAppEnabled() {
        return inAppEnabled;
    }

    public void setInAppEnabled(Boolean inAppEnabled) {
        this.inAppEnabled = inAppEnabled;
    }

    public Boolean getWebsocketToastEnabled() {
        return websocketToastEnabled;
    }

    public void setWebsocketToastEnabled(Boolean websocketToastEnabled) {
        this.websocketToastEnabled = websocketToastEnabled;
    }

    public NotificationCategory getMinSeverity() {
        return minSeverity;
    }

    public void setMinSeverity(NotificationCategory minSeverity) {
        this.minSeverity = minSeverity;
    }

    public Instant getMuteUntilUtc() {
        return muteUntilUtc;
    }

    public void setMuteUntilUtc(Instant muteUntilUtc) {
        this.muteUntilUtc = muteUntilUtc;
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
        NotificationPreferenceEntity that = (NotificationPreferenceEntity) o;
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
        return "NotificationPreferenceEntity{id=" + id + ", eventSource='" + eventSource + "', minSeverity=" + minSeverity + "}";
    }
}
