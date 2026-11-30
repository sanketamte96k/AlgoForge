package com.algoforge.entity;

import com.algoforge.common.persistence.UuidV7Generator;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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
@Table(name = "realized_pnl_records")
public class RealizedPnlRecordEntity {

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
    @JoinColumn(name = "instrument_id", nullable = false, updatable = false)
    private InstrumentEntity instrument;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "position_id", updatable = false)
    private PositionEntity position;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "paper_position_id", updatable = false)
    private PaperPositionEntity paperPosition;

    @Column(name = "idempotency_key", nullable = false, unique = true, updatable = false, length = 128)
    private String idempotencyKey;

    @Column(name = "settlement_currency", nullable = false, updatable = false, length = 16)
    private String settlementCurrency;

    @Column(name = "closed_qty", nullable = false, updatable = false, precision = 28, scale = 12)
    private BigDecimal closedQty;

    @Column(name = "gross_realized_pnl", nullable = false, updatable = false, precision = 24, scale = 8)
    private BigDecimal grossRealizedPnl;

    @Column(name = "allocated_fee_cost", nullable = false, updatable = false, precision = 24, scale = 8)
    private BigDecimal allocatedFeeCost;

    @Column(name = "allocated_funding_signed", nullable = false, updatable = false, precision = 24, scale = 8)
    private BigDecimal allocatedFundingSigned;

    @Column(name = "analytical_slippage_vs_req", nullable = false, updatable = false, precision = 24, scale = 8)
    private BigDecimal analyticalSlippageVsReq = BigDecimal.ZERO;

    @Column(name = "net_realized_pnl_lifetime", nullable = false, updatable = false, precision = 24, scale = 8)
    private BigDecimal netRealizedPnlLifetime;

    @Column(name = "reporting_currency", updatable = false, length = 16)
    private String reportingCurrency;

    @Column(name = "net_realized_pnl_reporting", updatable = false, precision = 24, scale = 8)
    private BigDecimal netRealizedPnlReporting;

    @Column(name = "realized_at_utc", nullable = false, updatable = false)
    private Instant realizedAtUtc;

    @PrePersist
    protected void onCreate() {
        if (this.externalUuid == null) {
            this.externalUuid = UuidV7Generator.generate();
        }
        if (this.analyticalSlippageVsReq == null) {
            this.analyticalSlippageVsReq = BigDecimal.ZERO;
        }
        if (this.realizedAtUtc == null) {
            this.realizedAtUtc = Instant.now();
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

    public InstrumentEntity getInstrument() {
        return instrument;
    }

    public void setInstrument(InstrumentEntity instrument) {
        this.instrument = instrument;
    }

    public PositionEntity getPosition() {
        return position;
    }

    public void setPosition(PositionEntity position) {
        this.position = position;
    }

    public PaperPositionEntity getPaperPosition() {
        return paperPosition;
    }

    public void setPaperPosition(PaperPositionEntity paperPosition) {
        this.paperPosition = paperPosition;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public void setIdempotencyKey(String idempotencyKey) {
        this.idempotencyKey = idempotencyKey;
    }

    public String getSettlementCurrency() {
        return settlementCurrency;
    }

    public void setSettlementCurrency(String settlementCurrency) {
        this.settlementCurrency = settlementCurrency;
    }

    public BigDecimal getClosedQty() {
        return closedQty;
    }

    public void setClosedQty(BigDecimal closedQty) {
        this.closedQty = closedQty;
    }

    public BigDecimal getGrossRealizedPnl() {
        return grossRealizedPnl;
    }

    public void setGrossRealizedPnl(BigDecimal grossRealizedPnl) {
        this.grossRealizedPnl = grossRealizedPnl;
    }

    public BigDecimal getAllocatedFeeCost() {
        return allocatedFeeCost;
    }

    public void setAllocatedFeeCost(BigDecimal allocatedFeeCost) {
        this.allocatedFeeCost = allocatedFeeCost;
    }

    public BigDecimal getAllocatedFundingSigned() {
        return allocatedFundingSigned;
    }

    public void setAllocatedFundingSigned(BigDecimal allocatedFundingSigned) {
        this.allocatedFundingSigned = allocatedFundingSigned;
    }

    public BigDecimal getAnalyticalSlippageVsReq() {
        return analyticalSlippageVsReq;
    }

    public void setAnalyticalSlippageVsReq(BigDecimal analyticalSlippageVsReq) {
        this.analyticalSlippageVsReq = analyticalSlippageVsReq;
    }

    public BigDecimal getNetRealizedPnlLifetime() {
        return netRealizedPnlLifetime;
    }

    public void setNetRealizedPnlLifetime(BigDecimal netRealizedPnlLifetime) {
        this.netRealizedPnlLifetime = netRealizedPnlLifetime;
    }

    public String getReportingCurrency() {
        return reportingCurrency;
    }

    public void setReportingCurrency(String reportingCurrency) {
        this.reportingCurrency = reportingCurrency;
    }

    public BigDecimal getNetRealizedPnlReporting() {
        return netRealizedPnlReporting;
    }

    public void setNetRealizedPnlReporting(BigDecimal netRealizedPnlReporting) {
        this.netRealizedPnlReporting = netRealizedPnlReporting;
    }

    public Instant getRealizedAtUtc() {
        return realizedAtUtc;
    }

    public void setRealizedAtUtc(Instant realizedAtUtc) {
        this.realizedAtUtc = realizedAtUtc;
    }

    @Override
    public final boolean equals(Object o) {
        if (this == o) return true;
        if (o == null) return false;
        Class<?> oClass = o instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : o.getClass();
        Class<?> thisClass = this instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : this.getClass();
        if (thisClass != oClass) return false;
        RealizedPnlRecordEntity that = (RealizedPnlRecordEntity) o;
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
        return "RealizedPnlRecordEntity{id=" + id + ", settlementCurrency='" + settlementCurrency + "', netRealizedPnlLifetime=" + netRealizedPnlLifetime + ", idempotencyKey='" + idempotencyKey + "'}";
    }
}
