package com.algoforge.entity;

import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.enums.ReversibleTradeTransactionCategory;
import com.algoforge.enums.TradeTransactionCategory;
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
import jakarta.persistence.OneToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.proxy.HibernateProxy;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "trade_transactions")
public class TradeTransactionEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @JdbcTypeCode(SqlTypes.BINARY)
    @Column(name = "external_uuid", nullable = false, unique = true, updatable = false, columnDefinition = "BINARY(16)")
    private UUID externalUuid;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "trading_session_id", nullable = false, updatable = false)
    private TradingSessionEntity tradingSession;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "portfolio_id", nullable = false, updatable = false)
    private PortfolioEntity portfolio;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "order_id", updatable = false)
    private OrderEntity order;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "order_fill_id", updatable = false)
    private OrderFillEntity orderFill;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "position_id", updatable = false)
    private PositionEntity position;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reversal_of_tx_id", unique = true, updatable = false)
    private TradeTransactionEntity reversalOfTx;

    @Column(name = "idempotency_key", nullable = false, unique = true, updatable = false, length = 128)
    private String idempotencyKey;

    @Column(name = "correlation_id", nullable = false, updatable = false, length = 64)
    private String correlationId;

    @Enumerated(EnumType.STRING)
    @Column(
        name = "tx_category",
        nullable = false,
        updatable = false,
        columnDefinition = "ENUM('REALIZED_GROSS_PNL','TRADING_FEE','FUNDING_PAYMENT','CORRECTION_REVERSAL')"
    )
    private TradeTransactionCategory txCategory;

    @Enumerated(EnumType.STRING)
    @Column(
        name = "reversed_tx_category",
        updatable = false,
        columnDefinition = "ENUM('REALIZED_GROSS_PNL','TRADING_FEE','FUNDING_PAYMENT')"
    )
    private ReversibleTradeTransactionCategory reversedTxCategory;

    @Column(name = "currency", nullable = false, updatable = false, length = 16)
    private String currency;

    @Column(name = "signed_amount", nullable = false, updatable = false, precision = 24, scale = 8)
    private BigDecimal signedAmount;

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

    public TradingSessionEntity getTradingSession() {
        return tradingSession;
    }

    public void setTradingSession(TradingSessionEntity tradingSession) {
        this.tradingSession = tradingSession;
    }

    public PortfolioEntity getPortfolio() {
        return portfolio;
    }

    public void setPortfolio(PortfolioEntity portfolio) {
        this.portfolio = portfolio;
    }

    public OrderEntity getOrder() {
        return order;
    }

    public void setOrder(OrderEntity order) {
        this.order = order;
    }

    public OrderFillEntity getOrderFill() {
        return orderFill;
    }

    public void setOrderFill(OrderFillEntity orderFill) {
        this.orderFill = orderFill;
    }

    public PositionEntity getPosition() {
        return position;
    }

    public void setPosition(PositionEntity position) {
        this.position = position;
    }

    public TradeTransactionEntity getReversalOfTx() {
        return reversalOfTx;
    }

    public void setReversalOfTx(TradeTransactionEntity reversalOfTx) {
        this.reversalOfTx = reversalOfTx;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public void setIdempotencyKey(String idempotencyKey) {
        this.idempotencyKey = idempotencyKey;
    }

    public String getCorrelationId() {
        return correlationId;
    }

    public void setCorrelationId(String correlationId) {
        this.correlationId = correlationId;
    }

    public TradeTransactionCategory getTxCategory() {
        return txCategory;
    }

    public void setTxCategory(TradeTransactionCategory txCategory) {
        this.txCategory = txCategory;
    }

    public ReversibleTradeTransactionCategory getReversedTxCategory() {
        return reversedTxCategory;
    }

    public void setReversedTxCategory(ReversibleTradeTransactionCategory reversedTxCategory) {
        this.reversedTxCategory = reversedTxCategory;
    }

    public String getCurrency() {
        return currency;
    }

    public void setCurrency(String currency) {
        this.currency = currency;
    }

    public BigDecimal getSignedAmount() {
        return signedAmount;
    }

    public void setSignedAmount(BigDecimal signedAmount) {
        this.signedAmount = signedAmount;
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
        TradeTransactionEntity that = (TradeTransactionEntity) o;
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
        return "TradeTransactionEntity{id=" + id + ", txCategory=" + txCategory + ", currency='" + currency + "', idempotencyKey='" + idempotencyKey + "'}";
    }
}
