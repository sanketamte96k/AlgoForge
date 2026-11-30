package com.algoforge.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import java.util.Objects;
import org.hibernate.proxy.HibernateProxy;

@Entity
@Table(
    name = "exchange_order_mappings",
    uniqueConstraints = {
        @UniqueConstraint(name = "uq_eom_acct_exch_ord", columnNames = {"exchange_account_id", "exchange_order_id"}),
        @UniqueConstraint(name = "uq_eom_acct_client_ord", columnNames = {"exchange_account_id", "client_order_id"})
    }
)
public class ExchangeOrderMappingEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false, unique = true, updatable = false)
    private OrderEntity order;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "exchange_account_id", nullable = false, updatable = false)
    private ExchangeAccountEntity exchangeAccount;

    @Column(name = "exchange_order_id", nullable = false, updatable = false, length = 128)
    private String exchangeOrderId;

    @Column(name = "client_order_id", nullable = false, updatable = false, length = 64)
    private String clientOrderId;

    @Column(name = "exchange_raw_status", length = 48)
    private String exchangeRawStatus;

    @Column(name = "first_seen_at_utc", nullable = false, updatable = false)
    private Instant firstSeenAtUtc;

    @Column(name = "last_synced_at_utc", nullable = false)
    private Instant lastSyncedAtUtc;

    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();
        if (this.firstSeenAtUtc == null) {
            this.firstSeenAtUtc = now;
        }
        if (this.lastSyncedAtUtc == null) {
            this.lastSyncedAtUtc = now;
        }
    }

    public Long getId() {
        return id;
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

    public String getExchangeOrderId() {
        return exchangeOrderId;
    }

    public void setExchangeOrderId(String exchangeOrderId) {
        this.exchangeOrderId = exchangeOrderId;
    }

    public String getClientOrderId() {
        return clientOrderId;
    }

    public void setClientOrderId(String clientOrderId) {
        this.clientOrderId = clientOrderId;
    }

    public String getExchangeRawStatus() {
        return exchangeRawStatus;
    }

    public void setExchangeRawStatus(String exchangeRawStatus) {
        this.exchangeRawStatus = exchangeRawStatus;
    }

    public Instant getFirstSeenAtUtc() {
        return firstSeenAtUtc;
    }

    public void setFirstSeenAtUtc(Instant firstSeenAtUtc) {
        this.firstSeenAtUtc = firstSeenAtUtc;
    }

    public Instant getLastSyncedAtUtc() {
        return lastSyncedAtUtc;
    }

    public void setLastSyncedAtUtc(Instant lastSyncedAtUtc) {
        this.lastSyncedAtUtc = lastSyncedAtUtc;
    }

    @Override
    public final boolean equals(Object o) {
        if (this == o) return true;
        if (o == null) return false;
        Class<?> oClass = o instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : o.getClass();
        Class<?> thisClass = this instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : this.getClass();
        if (thisClass != oClass) return false;
        ExchangeOrderMappingEntity that = (ExchangeOrderMappingEntity) o;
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
        return "ExchangeOrderMappingEntity{id=" + id + ", exchangeOrderId='" + exchangeOrderId + "', clientOrderId='" + clientOrderId + "'}";
    }
}
