package com.algoforge.entity;

import com.algoforge.enums.ExchangeChannelConnectionState;
import com.algoforge.enums.ExchangeChannelType;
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
@Table(name = "exchange_connection_events")
public class ExchangeConnectionEventEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "exchange_id", nullable = false, updatable = false)
    private ExchangeEntity exchange;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "exchange_account_id", updatable = false)
    private ExchangeAccountEntity exchangeAccount;

    @Enumerated(EnumType.STRING)
    @Column(
        name = "channel_type",
        nullable = false,
        updatable = false,
        columnDefinition = "ENUM('REST','WEBSOCKET_PUBLIC','WEBSOCKET_PRIVATE')"
    )
    private ExchangeChannelType channelType;

    @Enumerated(EnumType.STRING)
    @Column(
        name = "connection_state",
        nullable = false,
        updatable = false,
        columnDefinition = "ENUM('DISCONNECTED','CONNECTING','CONNECTED','DEGRADED','RATE_LIMITED')"
    )
    private ExchangeChannelConnectionState connectionState;

    @Column(name = "reason_detail", nullable = false, updatable = false, length = 255)
    private String reasonDetail;

    @Column(name = "occurred_at_utc", nullable = false, updatable = false)
    private Instant occurredAtUtc;

    @PrePersist
    protected void onCreate() {
        if (this.occurredAtUtc == null) {
            this.occurredAtUtc = Instant.now();
        }
    }

    public Long getId() {
        return id;
    }

    public ExchangeEntity getExchange() {
        return exchange;
    }

    public void setExchange(ExchangeEntity exchange) {
        this.exchange = exchange;
    }

    public ExchangeAccountEntity getExchangeAccount() {
        return exchangeAccount;
    }

    public void setExchangeAccount(ExchangeAccountEntity exchangeAccount) {
        this.exchangeAccount = exchangeAccount;
    }

    public ExchangeChannelType getChannelType() {
        return channelType;
    }

    public void setChannelType(ExchangeChannelType channelType) {
        this.channelType = channelType;
    }

    public ExchangeChannelConnectionState getConnectionState() {
        return connectionState;
    }

    public void setConnectionState(ExchangeChannelConnectionState connectionState) {
        this.connectionState = connectionState;
    }

    public String getReasonDetail() {
        return reasonDetail;
    }

    public void setReasonDetail(String reasonDetail) {
        this.reasonDetail = reasonDetail;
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
        ExchangeConnectionEventEntity that = (ExchangeConnectionEventEntity) o;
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
        return "ExchangeConnectionEventEntity{id=" + id + ", channelType=" + channelType + ", connectionState=" + connectionState + "}";
    }
}
