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
@Table(name = "funding_records")
public class FundingRecordEntity {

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

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "funding_rate_record_id", updatable = false)
    private FundingRateRecordEntity fundingRateRecord;

    @Column(name = "idempotency_key", nullable = false, unique = true, updatable = false, length = 128)
    private String idempotencyKey;

    @Column(name = "funding_currency", nullable = false, updatable = false, length = 16)
    private String fundingCurrency;

    @Column(name = "position_notional", nullable = false, updatable = false, precision = 24, scale = 8)
    private BigDecimal positionNotional;

    @Column(name = "applied_rate", nullable = false, updatable = false, precision = 12, scale = 8)
    private BigDecimal appliedRate;

    @Column(name = "signed_funding_amount", nullable = false, updatable = false, precision = 24, scale = 8)
    private BigDecimal signedFundingAmount;

    @Column(name = "reporting_currency", updatable = false, length = 16)
    private String reportingCurrency;

    @Column(name = "funding_reporting_equiv", updatable = false, precision = 24, scale = 8)
    private BigDecimal fundingReportingEquiv;

    @Column(name = "settled_at_utc", nullable = false, updatable = false)
    private Instant settledAtUtc;

    @PrePersist
    protected void onCreate() {
        if (this.externalUuid == null) {
            this.externalUuid = UuidV7Generator.generate();
        }
        if (this.settledAtUtc == null) {
            this.settledAtUtc = Instant.now();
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

    public FundingRateRecordEntity getFundingRateRecord() {
        return fundingRateRecord;
    }

    public void setFundingRateRecord(FundingRateRecordEntity fundingRateRecord) {
        this.fundingRateRecord = fundingRateRecord;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public void setIdempotencyKey(String idempotencyKey) {
        this.idempotencyKey = idempotencyKey;
    }

    public String getFundingCurrency() {
        return fundingCurrency;
    }

    public void setFundingCurrency(String fundingCurrency) {
        this.fundingCurrency = fundingCurrency;
    }

    public BigDecimal getPositionNotional() {
        return positionNotional;
    }

    public void setPositionNotional(BigDecimal positionNotional) {
        this.positionNotional = positionNotional;
    }

    public BigDecimal getAppliedRate() {
        return appliedRate;
    }

    public void setAppliedRate(BigDecimal appliedRate) {
        this.appliedRate = appliedRate;
    }

    public BigDecimal getSignedFundingAmount() {
        return signedFundingAmount;
    }

    public void setSignedFundingAmount(BigDecimal signedFundingAmount) {
        this.signedFundingAmount = signedFundingAmount;
    }

    public String getReportingCurrency() {
        return reportingCurrency;
    }

    public void setReportingCurrency(String reportingCurrency) {
        this.reportingCurrency = reportingCurrency;
    }

    public BigDecimal getFundingReportingEquiv() {
        return fundingReportingEquiv;
    }

    public void setFundingReportingEquiv(BigDecimal fundingReportingEquiv) {
        this.fundingReportingEquiv = fundingReportingEquiv;
    }

    public Instant getSettledAtUtc() {
        return settledAtUtc;
    }

    public void setSettledAtUtc(Instant settledAtUtc) {
        this.settledAtUtc = settledAtUtc;
    }

    @Override
    public final boolean equals(Object o) {
        if (this == o) return true;
        if (o == null) return false;
        Class<?> oClass = o instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : o.getClass();
        Class<?> thisClass = this instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : this.getClass();
        if (thisClass != oClass) return false;
        FundingRecordEntity that = (FundingRecordEntity) o;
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
        return "FundingRecordEntity{id=" + id + ", fundingCurrency='" + fundingCurrency + "', signedFundingAmount=" + signedFundingAmount + "}";
    }
}
