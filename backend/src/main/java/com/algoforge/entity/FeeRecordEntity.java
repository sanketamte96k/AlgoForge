package com.algoforge.entity;

import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.enums.FeeRole;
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
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.proxy.HibernateProxy;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "fee_records")
public class FeeRecordEntity {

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

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "order_id", updatable = false)
    private OrderEntity order;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "order_fill_id", updatable = false)
    private OrderFillEntity orderFill;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "paper_order_id", updatable = false)
    private PaperOrderEntity paperOrder;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "paper_order_fill_id", updatable = false)
    private PaperOrderFillEntity paperOrderFill;

    @Column(name = "idempotency_key", nullable = false, unique = true, updatable = false, length = 128)
    private String idempotencyKey;

    @Column(name = "fee_currency", nullable = false, updatable = false, length = 16)
    private String feeCurrency;

    @Column(name = "fee_amount", nullable = false, updatable = false, precision = 24, scale = 8)
    private BigDecimal feeAmount;

    @Column(name = "reporting_currency", updatable = false, length = 16)
    private String reportingCurrency;

    @Column(name = "fee_reporting_equiv", updatable = false, precision = 24, scale = 8)
    private BigDecimal feeReportingEquiv;

    @Enumerated(EnumType.STRING)
    @Column(name = "fee_role", nullable = false, updatable = false, columnDefinition = "ENUM('MAKER','TAKER','LIQUIDATION','OTHER')")
    private FeeRole feeRole;

    @Column(name = "charged_at_utc", nullable = false, updatable = false)
    private Instant chargedAtUtc;

    @PrePersist
    protected void onCreate() {
        if (this.externalUuid == null) {
            this.externalUuid = UuidV7Generator.generate();
        }
        if (this.chargedAtUtc == null) {
            this.chargedAtUtc = Instant.now();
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

    public PaperOrderEntity getPaperOrder() {
        return paperOrder;
    }

    public void setPaperOrder(PaperOrderEntity paperOrder) {
        this.paperOrder = paperOrder;
    }

    public PaperOrderFillEntity getPaperOrderFill() {
        return paperOrderFill;
    }

    public void setPaperOrderFill(PaperOrderFillEntity paperOrderFill) {
        this.paperOrderFill = paperOrderFill;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public void setIdempotencyKey(String idempotencyKey) {
        this.idempotencyKey = idempotencyKey;
    }

    public String getFeeCurrency() {
        return feeCurrency;
    }

    public void setFeeCurrency(String feeCurrency) {
        this.feeCurrency = feeCurrency;
    }

    public BigDecimal getFeeAmount() {
        return feeAmount;
    }

    public void setFeeAmount(BigDecimal feeAmount) {
        this.feeAmount = feeAmount;
    }

    public String getReportingCurrency() {
        return reportingCurrency;
    }

    public void setReportingCurrency(String reportingCurrency) {
        this.reportingCurrency = reportingCurrency;
    }

    public BigDecimal getFeeReportingEquiv() {
        return feeReportingEquiv;
    }

    public void setFeeReportingEquiv(BigDecimal feeReportingEquiv) {
        this.feeReportingEquiv = feeReportingEquiv;
    }

    public FeeRole getFeeRole() {
        return feeRole;
    }

    public void setFeeRole(FeeRole feeRole) {
        this.feeRole = feeRole;
    }

    public Instant getChargedAtUtc() {
        return chargedAtUtc;
    }

    public void setChargedAtUtc(Instant chargedAtUtc) {
        this.chargedAtUtc = chargedAtUtc;
    }

    @Override
    public final boolean equals(Object o) {
        if (this == o) return true;
        if (o == null) return false;
        Class<?> oClass = o instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : o.getClass();
        Class<?> thisClass = this instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : this.getClass();
        if (thisClass != oClass) return false;
        FeeRecordEntity that = (FeeRecordEntity) o;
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
        return "FeeRecordEntity{id=" + id + ", feeRole=" + feeRole + ", feeCurrency='" + feeCurrency + "', feeAmount=" + feeAmount + "}";
    }
}
