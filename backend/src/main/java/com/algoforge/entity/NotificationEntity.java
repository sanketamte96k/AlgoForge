package com.algoforge.entity;

import com.algoforge.common.persistence.UuidV7Generator;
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
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.proxy.HibernateProxy;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "notifications")
public class NotificationEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @JdbcTypeCode(SqlTypes.BINARY)
    @Column(name = "external_uuid", nullable = false, unique = true, updatable = false, columnDefinition = "BINARY(16)")
    private UUID externalUuid;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    private UserEntity user;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "notification_template_id", updatable = false)
    private NotificationTemplateEntity notificationTemplate;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "strategy_version_id", updatable = false)
    private StrategyVersionEntity strategyVersion;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "order_id", updatable = false)
    private OrderEntity order;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "paper_trading_session_id", updatable = false)
    private PaperTradingSessionEntity paperTradingSession;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "paper_order_id", updatable = false)
    private PaperOrderEntity paperOrder;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "risk_event_id", updatable = false)
    private RiskEventEntity riskEvent;

    @Enumerated(EnumType.STRING)
    @Column(name = "category", nullable = false, updatable = false, columnDefinition = "ENUM('CRITICAL','WARNING','INFORMATIONAL')")
    private NotificationCategory category;

    @Column(name = "event_source", nullable = false, updatable = false, length = 64)
    private String eventSource;

    @Column(name = "title", nullable = false, updatable = false, length = 180)
    private String title;

    @Column(name = "message", nullable = false, updatable = false, columnDefinition = "TEXT")
    private String message;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "metadata_json", updatable = false, columnDefinition = "JSON")
    private String metadataJson;

    @Column(name = "is_read", nullable = false)
    private Boolean isRead = Boolean.FALSE;

    @Column(name = "read_at_utc")
    private Instant readAtUtc;

    @Column(name = "deleted_at_utc")
    private Instant deletedAtUtc;

    @Column(name = "correlation_id", updatable = false, length = 64)
    private String correlationId;

    @Column(name = "idempotency_key", updatable = false, length = 128)
    private String idempotencyKey;

    @Column(name = "created_at_utc", nullable = false, updatable = false)
    private Instant createdAtUtc;

    @PrePersist
    protected void onCreate() {
        if (this.externalUuid == null) {
            this.externalUuid = UuidV7Generator.generate();
        }
        if (this.isRead == null) {
            this.isRead = Boolean.FALSE;
        }
        if (this.createdAtUtc == null) {
            this.createdAtUtc = Instant.now();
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

    public NotificationTemplateEntity getNotificationTemplate() {
        return notificationTemplate;
    }

    public void setNotificationTemplate(NotificationTemplateEntity notificationTemplate) {
        this.notificationTemplate = notificationTemplate;
    }

    public StrategyVersionEntity getStrategyVersion() {
        return strategyVersion;
    }

    public void setStrategyVersion(StrategyVersionEntity strategyVersion) {
        this.strategyVersion = strategyVersion;
    }

    public OrderEntity getOrder() {
        return order;
    }

    public void setOrder(OrderEntity order) {
        this.order = order;
    }

    public PaperTradingSessionEntity getPaperTradingSession() {
        return paperTradingSession;
    }

    public void setPaperTradingSession(PaperTradingSessionEntity paperTradingSession) {
        this.paperTradingSession = paperTradingSession;
    }

    public PaperOrderEntity getPaperOrder() {
        return paperOrder;
    }

    public void setPaperOrder(PaperOrderEntity paperOrder) {
        this.paperOrder = paperOrder;
    }

    public RiskEventEntity getRiskEvent() {
        return riskEvent;
    }

    public void setRiskEvent(RiskEventEntity riskEvent) {
        this.riskEvent = riskEvent;
    }

    public NotificationCategory getCategory() {
        return category;
    }

    public void setCategory(NotificationCategory category) {
        this.category = category;
    }

    public String getEventSource() {
        return eventSource;
    }

    public void setEventSource(String eventSource) {
        this.eventSource = eventSource;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public String getMetadataJson() {
        return metadataJson;
    }

    public void setMetadataJson(String metadataJson) {
        this.metadataJson = metadataJson;
    }

    public Boolean getIsRead() {
        return isRead;
    }

    public void setIsRead(Boolean isRead) {
        this.isRead = isRead;
    }

    public Instant getReadAtUtc() {
        return readAtUtc;
    }

    public void setReadAtUtc(Instant readAtUtc) {
        this.readAtUtc = readAtUtc;
    }

    public Instant getDeletedAtUtc() {
        return deletedAtUtc;
    }

    public void setDeletedAtUtc(Instant deletedAtUtc) {
        this.deletedAtUtc = deletedAtUtc;
    }

    public String getCorrelationId() {
        return correlationId;
    }

    public void setCorrelationId(String correlationId) {
        this.correlationId = correlationId;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public void setIdempotencyKey(String idempotencyKey) {
        this.idempotencyKey = idempotencyKey;
    }

    public Instant getCreatedAtUtc() {
        return createdAtUtc;
    }

    @Override
    public final boolean equals(Object o) {
        if (this == o) return true;
        if (o == null) return false;
        Class<?> oClass = o instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : o.getClass();
        Class<?> thisClass = this instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : this.getClass();
        if (thisClass != oClass) return false;
        NotificationEntity that = (NotificationEntity) o;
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
        return "NotificationEntity{id=" + id + ", category=" + category + ", eventSource='" + eventSource + "', isRead=" + isRead + "}";
    }
}
