package com.algoforge.entity;

import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.enums.EnvironmentMode;
import com.algoforge.enums.ExchangeConnectionStatus;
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
@Table(name = "exchange_accounts")
public class ExchangeAccountEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @JdbcTypeCode(SqlTypes.BINARY)
    @Column(name = "external_uuid", nullable = false, unique = true, updatable = false, columnDefinition = "BINARY(16)")
    private UUID externalUuid;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private UserEntity user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "exchange_id", nullable = false)
    private ExchangeEntity exchange;

    @Column(name = "account_label", nullable = false, length = 80)
    private String accountLabel;

    @Enumerated(EnumType.STRING)
    @Column(name = "environment_mode", nullable = false, columnDefinition = "ENUM('SANDBOX','PRODUCTION')")
    private EnvironmentMode environmentMode;

    @Enumerated(EnumType.STRING)
    @Column(name = "connection_status", nullable = false, columnDefinition = "ENUM('DISCONNECTED','CONNECTING','CONNECTED','DEGRADED')")
    private ExchangeConnectionStatus connectionStatus = ExchangeConnectionStatus.DISCONNECTED;

    @Column(name = "live_trading_enabled", nullable = false)
    private Boolean liveTradingEnabled = Boolean.FALSE;

    @Column(name = "withdrawals_disabled_verified", nullable = false)
    private Boolean withdrawalsDisabledVerified = Boolean.FALSE;

    @Column(name = "last_heartbeat_utc")
    private Instant lastHeartbeatUtc;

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
        if (this.connectionStatus == null) {
            this.connectionStatus = ExchangeConnectionStatus.DISCONNECTED;
        }
        if (this.liveTradingEnabled == null) {
            this.liveTradingEnabled = Boolean.FALSE;
        }
        if (this.withdrawalsDisabledVerified == null) {
            this.withdrawalsDisabledVerified = Boolean.FALSE;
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

    public UserEntity getUser() {
        return user;
    }

    public void setUser(UserEntity user) {
        this.user = user;
    }

    public ExchangeEntity getExchange() {
        return exchange;
    }

    public void setExchange(ExchangeEntity exchange) {
        this.exchange = exchange;
    }

    public String getAccountLabel() {
        return accountLabel;
    }

    public void setAccountLabel(String accountLabel) {
        this.accountLabel = accountLabel;
    }

    public EnvironmentMode getEnvironmentMode() {
        return environmentMode;
    }

    public void setEnvironmentMode(EnvironmentMode environmentMode) {
        this.environmentMode = environmentMode;
    }

    public ExchangeConnectionStatus getConnectionStatus() {
        return connectionStatus;
    }

    public void setConnectionStatus(ExchangeConnectionStatus connectionStatus) {
        this.connectionStatus = connectionStatus;
    }

    public Boolean getLiveTradingEnabled() {
        return liveTradingEnabled;
    }

    public void setLiveTradingEnabled(Boolean liveTradingEnabled) {
        this.liveTradingEnabled = liveTradingEnabled;
    }

    public Boolean getWithdrawalsDisabledVerified() {
        return withdrawalsDisabledVerified;
    }

    public void setWithdrawalsDisabledVerified(Boolean withdrawalsDisabledVerified) {
        this.withdrawalsDisabledVerified = withdrawalsDisabledVerified;
    }

    public Instant getLastHeartbeatUtc() {
        return lastHeartbeatUtc;
    }

    public void setLastHeartbeatUtc(Instant lastHeartbeatUtc) {
        this.lastHeartbeatUtc = lastHeartbeatUtc;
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
        ExchangeAccountEntity that = (ExchangeAccountEntity) o;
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
        return "ExchangeAccountEntity{id=" + id + ", accountLabel='" + accountLabel
            + "', environmentMode=" + environmentMode + ", connectionStatus=" + connectionStatus + "}";
    }
}
