package com.algoforge.entity;

import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.enums.LiquidityRole;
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
import jakarta.persistence.UniqueConstraint;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.proxy.HibernateProxy;
import org.hibernate.type.SqlTypes;

@Entity
@Table(
    name = "order_fills",
    uniqueConstraints = @UniqueConstraint(name = "uq_of_acct_fill", columnNames = {"exchange_account_id", "exchange_fill_id"})
)
public class OrderFillEntity {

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

    @Column(name = "exchange_fill_id", nullable = false, updatable = false, length = 128)
    private String exchangeFillId;

    @Column(name = "idempotency_key", nullable = false, unique = true, updatable = false, length = 128)
    private String idempotencyKey;

    @Column(name = "fill_quantity", nullable = false, updatable = false, precision = 28, scale = 12)
    private BigDecimal fillQuantity;

    @Column(name = "fill_price", nullable = false, updatable = false, precision = 24, scale = 8)
    private BigDecimal fillPrice;

    @Column(name = "fee_amount", nullable = false, updatable = false, precision = 24, scale = 8)
    private BigDecimal feeAmount;

    @Column(name = "fee_currency", nullable = false, updatable = false, length = 16)
    private String feeCurrency;

    @Column(name = "slippage_bps", nullable = false, updatable = false, precision = 12, scale = 6)
    private BigDecimal slippageBps = BigDecimal.ZERO;

    @Enumerated(EnumType.STRING)
    @Column(name = "liquidity_role", nullable = false, updatable = false, columnDefinition = "ENUM('MAKER','TAKER','UNKNOWN')")
    private LiquidityRole liquidityRole;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "payload_sha256", nullable = false, updatable = false, length = 64, columnDefinition = "CHAR(64)")
    private String payloadSha256;

    @Column(name = "filled_at_utc", nullable = false, updatable = false)
    private Instant filledAtUtc;

    @PrePersist
    protected void onCreate() {
        if (this.externalUuid == null) {
            this.externalUuid = UuidV7Generator.generate();
        }
        if (this.slippageBps == null) {
            this.slippageBps = BigDecimal.ZERO;
        }
        if (this.filledAtUtc == null) {
            this.filledAtUtc = Instant.now();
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

    public String getExchangeFillId() {
        return exchangeFillId;
    }

    public void setExchangeFillId(String exchangeFillId) {
        this.exchangeFillId = exchangeFillId;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public void setIdempotencyKey(String idempotencyKey) {
        this.idempotencyKey = idempotencyKey;
    }

    public BigDecimal getFillQuantity() {
        return fillQuantity;
    }

    public void setFillQuantity(BigDecimal fillQuantity) {
        this.fillQuantity = fillQuantity;
    }

    public BigDecimal getFillPrice() {
        return fillPrice;
    }

    public void setFillPrice(BigDecimal fillPrice) {
        this.fillPrice = fillPrice;
    }

    public BigDecimal getFeeAmount() {
        return feeAmount;
    }

    public void setFeeAmount(BigDecimal feeAmount) {
        this.feeAmount = feeAmount;
    }

    public String getFeeCurrency() {
        return feeCurrency;
    }

    public void setFeeCurrency(String feeCurrency) {
        this.feeCurrency = feeCurrency;
    }

    public BigDecimal getSlippageBps() {
        return slippageBps;
    }

    public void setSlippageBps(BigDecimal slippageBps) {
        this.slippageBps = slippageBps;
    }

    public LiquidityRole getLiquidityRole() {
        return liquidityRole;
    }

    public void setLiquidityRole(LiquidityRole liquidityRole) {
        this.liquidityRole = liquidityRole;
    }

    public String getPayloadSha256() {
        return payloadSha256;
    }

    public void setPayloadSha256(String payloadSha256) {
        this.payloadSha256 = payloadSha256;
    }

    public Instant getFilledAtUtc() {
        return filledAtUtc;
    }

    public void setFilledAtUtc(Instant filledAtUtc) {
        this.filledAtUtc = filledAtUtc;
    }

    @Override
    public final boolean equals(Object o) {
        if (this == o) return true;
        if (o == null) return false;
        Class<?> oClass = o instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : o.getClass();
        Class<?> thisClass = this instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : this.getClass();
        if (thisClass != oClass) return false;
        OrderFillEntity that = (OrderFillEntity) o;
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
        return "OrderFillEntity{id=" + id + ", exchangeFillId='" + exchangeFillId + "', fillQuantity=" + fillQuantity + ", fillPrice=" + fillPrice + "}";
    }
}
