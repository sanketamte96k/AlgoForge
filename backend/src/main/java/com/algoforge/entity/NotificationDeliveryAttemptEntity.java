package com.algoforge.entity;

import com.algoforge.enums.NotificationDeliveryChannel;
import com.algoforge.enums.NotificationDeliveryStatus;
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
import org.hibernate.proxy.HibernateProxy;

@Entity
@Table(name = "notification_delivery_attempts")
public class NotificationDeliveryAttemptEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "notification_id", nullable = false, updatable = false)
    private NotificationEntity notification;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_session_id", updatable = false)
    private UserSessionEntity userSession;

    @Enumerated(EnumType.STRING)
    @Column(
        name = "delivery_channel",
        nullable = false,
        updatable = false,
        columnDefinition = "ENUM('WEBSOCKET','IN_APP_POLL')"
    )
    private NotificationDeliveryChannel deliveryChannel;

    @Enumerated(EnumType.STRING)
    @Column(
        name = "delivery_status",
        nullable = false,
        columnDefinition = "ENUM('PENDING','DELIVERED','DROPPED_OFFLINE','ACKED')"
    )
    private NotificationDeliveryStatus deliveryStatus;

    @Column(name = "attempt_number", nullable = false, updatable = false, columnDefinition = "TINYINT UNSIGNED")
    private Byte attemptNumber = 1;

    @Column(name = "error_detail", length = 255)
    private String errorDetail;

    @Column(name = "attempted_at_utc", nullable = false, updatable = false)
    private Instant attemptedAtUtc;

    @PrePersist
    protected void onCreate() {
        if (this.attemptNumber == null) {
            this.attemptNumber = 1;
        }
        if (this.attemptedAtUtc == null) {
            this.attemptedAtUtc = Instant.now();
        }
    }

    public Long getId() {
        return id;
    }

    public NotificationEntity getNotification() {
        return notification;
    }

    public void setNotification(NotificationEntity notification) {
        this.notification = notification;
    }

    public UserSessionEntity getUserSession() {
        return userSession;
    }

    public void setUserSession(UserSessionEntity userSession) {
        this.userSession = userSession;
    }

    public NotificationDeliveryChannel getDeliveryChannel() {
        return deliveryChannel;
    }

    public void setDeliveryChannel(NotificationDeliveryChannel deliveryChannel) {
        this.deliveryChannel = deliveryChannel;
    }

    public NotificationDeliveryStatus getDeliveryStatus() {
        return deliveryStatus;
    }

    public void setDeliveryStatus(NotificationDeliveryStatus deliveryStatus) {
        this.deliveryStatus = deliveryStatus;
    }

    public Byte getAttemptNumber() {
        return attemptNumber;
    }

    public void setAttemptNumber(Byte attemptNumber) {
        this.attemptNumber = attemptNumber;
    }

    public String getErrorDetail() {
        return errorDetail;
    }

    public void setErrorDetail(String errorDetail) {
        this.errorDetail = errorDetail;
    }

    public Instant getAttemptedAtUtc() {
        return attemptedAtUtc;
    }

    public void setAttemptedAtUtc(Instant attemptedAtUtc) {
        this.attemptedAtUtc = attemptedAtUtc;
    }

    @Override
    public final boolean equals(Object o) {
        if (this == o) return true;
        if (o == null) return false;
        Class<?> oClass = o instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : o.getClass();
        Class<?> thisClass = this instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : this.getClass();
        if (thisClass != oClass) return false;
        NotificationDeliveryAttemptEntity that = (NotificationDeliveryAttemptEntity) o;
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
        return "NotificationDeliveryAttemptEntity{id=" + id + ", deliveryChannel=" + deliveryChannel + ", deliveryStatus=" + deliveryStatus + ", attemptNumber=" + attemptNumber + "}";
    }
}
