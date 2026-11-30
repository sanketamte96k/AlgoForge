package com.algoforge.entity;

import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.enums.PaperTransactionType;
import com.algoforge.enums.ReversiblePaperTransactionType;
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
@Table(name = "paper_transactions")
public class PaperTransactionEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @JdbcTypeCode(SqlTypes.BINARY)
    @Column(name = "external_uuid", nullable = false, unique = true, updatable = false, columnDefinition = "BINARY(16)")
    private UUID externalUuid;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "portfolio_id", nullable = false, updatable = false)
    private PortfolioEntity portfolio;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "paper_trading_session_id", nullable = false, updatable = false)
    private PaperTradingSessionEntity paperTradingSession;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "paper_order_id", updatable = false)
    private PaperOrderEntity paperOrder;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "paper_position_id", updatable = false)
    private PaperPositionEntity paperPosition;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reversal_of_tx_id", unique = true, updatable = false)
    private PaperTransactionEntity reversalOfTx;

    @Column(name = "idempotency_key", nullable = false, unique = true, updatable = false, length = 128)
    private String idempotencyKey;

    @Enumerated(EnumType.STRING)
    @Column(
        name = "tx_type",
        nullable = false,
        updatable = false,
        columnDefinition = "ENUM('REALIZED_GROSS_PNL','FEE','FUNDING','CORRECTION_REVERSAL','VIRTUAL_SEED')"
    )
    private PaperTransactionType txType;

    @Enumerated(EnumType.STRING)
    @Column(
        name = "reversed_tx_type",
        updatable = false,
        columnDefinition = "ENUM('REALIZED_GROSS_PNL','FEE','FUNDING','VIRTUAL_SEED')"
    )
    private ReversiblePaperTransactionType reversedTxType;

    @Column(name = "counts_toward_trading_pnl", nullable = false, updatable = false)
    private Boolean countsTowardTradingPnl;

    @Column(name = "settlement_currency", nullable = false, updatable = false, length = 16)
    private String settlementCurrency;

    @Column(name = "signed_amount_settlement", nullable = false, updatable = false, precision = 24, scale = 8)
    private BigDecimal signedAmountSettlement;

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

    public PortfolioEntity getPortfolio() {
        return portfolio;
    }

    public void setPortfolio(PortfolioEntity portfolio) {
        this.portfolio = portfolio;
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

    public PaperPositionEntity getPaperPosition() {
        return paperPosition;
    }

    public void setPaperPosition(PaperPositionEntity paperPosition) {
        this.paperPosition = paperPosition;
    }

    public PaperTransactionEntity getReversalOfTx() {
        return reversalOfTx;
    }

    public void setReversalOfTx(PaperTransactionEntity reversalOfTx) {
        this.reversalOfTx = reversalOfTx;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public void setIdempotencyKey(String idempotencyKey) {
        this.idempotencyKey = idempotencyKey;
    }

    public PaperTransactionType getTxType() {
        return txType;
    }

    public void setTxType(PaperTransactionType txType) {
        this.txType = txType;
    }

    public ReversiblePaperTransactionType getReversedTxType() {
        return reversedTxType;
    }

    public void setReversedTxType(ReversiblePaperTransactionType reversedTxType) {
        this.reversedTxType = reversedTxType;
    }

    public Boolean getCountsTowardTradingPnl() {
        return countsTowardTradingPnl;
    }

    public void setCountsTowardTradingPnl(Boolean countsTowardTradingPnl) {
        this.countsTowardTradingPnl = countsTowardTradingPnl;
    }

    public String getSettlementCurrency() {
        return settlementCurrency;
    }

    public void setSettlementCurrency(String settlementCurrency) {
        this.settlementCurrency = settlementCurrency;
    }

    public BigDecimal getSignedAmountSettlement() {
        return signedAmountSettlement;
    }

    public void setSignedAmountSettlement(BigDecimal signedAmountSettlement) {
        this.signedAmountSettlement = signedAmountSettlement;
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
        PaperTransactionEntity that = (PaperTransactionEntity) o;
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
        return "PaperTransactionEntity{id=" + id + ", txType=" + txType + ", settlementCurrency='" + settlementCurrency + "', idempotencyKey='" + idempotencyKey + "'}";
    }
}
