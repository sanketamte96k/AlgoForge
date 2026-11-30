package com.algoforge.entity;

import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.enums.PortfolioTransactionEntryType;
import com.algoforge.enums.ReversiblePortfolioEntryType;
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
@Table(name = "portfolio_transactions")
public class PortfolioTransactionEntity {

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

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reversal_of_tx_id", unique = true, updatable = false)
    private PortfolioTransactionEntity reversalOfTx;

    @Column(name = "idempotency_key", nullable = false, unique = true, updatable = false, length = 128)
    private String idempotencyKey;

    @Column(name = "correlation_id", nullable = false, updatable = false, length = 64)
    private String correlationId;

    @Enumerated(EnumType.STRING)
    @Column(
        name = "entry_type",
        nullable = false,
        updatable = false,
        columnDefinition = "ENUM('DEPOSIT','WITHDRAWAL','REALIZED_GROSS_PNL','FEE','FUNDING','MARGIN_LOCK','MARGIN_RELEASE','CORRECTION_REVERSAL')"
    )
    private PortfolioTransactionEntryType entryType;

    @Enumerated(EnumType.STRING)
    @Column(
        name = "reversed_entry_type",
        updatable = false,
        columnDefinition = "ENUM('DEPOSIT','WITHDRAWAL','REALIZED_GROSS_PNL','FEE','FUNDING','MARGIN_LOCK','MARGIN_RELEASE')"
    )
    private ReversiblePortfolioEntryType reversedEntryType;

    @Column(name = "counts_toward_trading_pnl", nullable = false, updatable = false)
    private Boolean countsTowardTradingPnl;

    @Column(name = "settlement_currency", nullable = false, updatable = false, length = 16)
    private String settlementCurrency;

    @Column(name = "signed_amount_settlement", nullable = false, updatable = false, precision = 24, scale = 8)
    private BigDecimal signedAmountSettlement;

    @Column(name = "margin_delta_settlement", nullable = false, updatable = false, precision = 24, scale = 8)
    private BigDecimal marginDeltaSettlement = BigDecimal.ZERO;

    @Column(name = "cash_balance_after", nullable = false, updatable = false, precision = 24, scale = 8)
    private BigDecimal cashBalanceAfter;

    @Column(name = "locked_margin_after", nullable = false, updatable = false, precision = 24, scale = 8)
    private BigDecimal lockedMarginAfter;

    @Column(name = "available_balance_after", nullable = false, updatable = false, precision = 24, scale = 8)
    private BigDecimal availableBalanceAfter;

    @Column(name = "reporting_currency", updatable = false, length = 16)
    private String reportingCurrency;

    @Column(name = "fx_rate_to_reporting", updatable = false, precision = 24, scale = 10)
    private BigDecimal fxRateToReporting;

    @Column(name = "amount_reporting_equiv", updatable = false, precision = 24, scale = 8)
    private BigDecimal amountReportingEquiv;

    @Column(name = "reference_entity_type", updatable = false, length = 48)
    private String referenceEntityType;

    @Column(name = "reference_entity_id", updatable = false)
    private Long referenceEntityId;

    @Column(name = "occurred_at_utc", nullable = false, updatable = false)
    private Instant occurredAtUtc;

    @PrePersist
    protected void onCreate() {
        if (this.externalUuid == null) {
            this.externalUuid = UuidV7Generator.generate();
        }
        if (this.marginDeltaSettlement == null) {
            this.marginDeltaSettlement = BigDecimal.ZERO;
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

    public PortfolioTransactionEntity getReversalOfTx() {
        return reversalOfTx;
    }

    public void setReversalOfTx(PortfolioTransactionEntity reversalOfTx) {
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

    public PortfolioTransactionEntryType getEntryType() {
        return entryType;
    }

    public void setEntryType(PortfolioTransactionEntryType entryType) {
        this.entryType = entryType;
    }

    public ReversiblePortfolioEntryType getReversedEntryType() {
        return reversedEntryType;
    }

    public void setReversedEntryType(ReversiblePortfolioEntryType reversedEntryType) {
        this.reversedEntryType = reversedEntryType;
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

    public BigDecimal getMarginDeltaSettlement() {
        return marginDeltaSettlement;
    }

    public void setMarginDeltaSettlement(BigDecimal marginDeltaSettlement) {
        this.marginDeltaSettlement = marginDeltaSettlement;
    }

    public BigDecimal getCashBalanceAfter() {
        return cashBalanceAfter;
    }

    public void setCashBalanceAfter(BigDecimal cashBalanceAfter) {
        this.cashBalanceAfter = cashBalanceAfter;
    }

    public BigDecimal getLockedMarginAfter() {
        return lockedMarginAfter;
    }

    public void setLockedMarginAfter(BigDecimal lockedMarginAfter) {
        this.lockedMarginAfter = lockedMarginAfter;
    }

    public BigDecimal getAvailableBalanceAfter() {
        return availableBalanceAfter;
    }

    public void setAvailableBalanceAfter(BigDecimal availableBalanceAfter) {
        this.availableBalanceAfter = availableBalanceAfter;
    }

    public String getReportingCurrency() {
        return reportingCurrency;
    }

    public void setReportingCurrency(String reportingCurrency) {
        this.reportingCurrency = reportingCurrency;
    }

    public BigDecimal getFxRateToReporting() {
        return fxRateToReporting;
    }

    public void setFxRateToReporting(BigDecimal fxRateToReporting) {
        this.fxRateToReporting = fxRateToReporting;
    }

    public BigDecimal getAmountReportingEquiv() {
        return amountReportingEquiv;
    }

    public void setAmountReportingEquiv(BigDecimal amountReportingEquiv) {
        this.amountReportingEquiv = amountReportingEquiv;
    }

    public String getReferenceEntityType() {
        return referenceEntityType;
    }

    public void setReferenceEntityType(String referenceEntityType) {
        this.referenceEntityType = referenceEntityType;
    }

    public Long getReferenceEntityId() {
        return referenceEntityId;
    }

    public void setReferenceEntityId(Long referenceEntityId) {
        this.referenceEntityId = referenceEntityId;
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
        PortfolioTransactionEntity that = (PortfolioTransactionEntity) o;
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
        return "PortfolioTransactionEntity{id=" + id + ", entryType=" + entryType + ", settlementCurrency='" + settlementCurrency + "', idempotencyKey='" + idempotencyKey + "'}";
    }
}
