package com.algoforge.entity;

import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.enums.ContractType;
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
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.proxy.HibernateProxy;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "exchange_contract_specs")
public class ExchangeContractSpecEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @JdbcTypeCode(SqlTypes.BINARY)
    @Column(name = "external_uuid", nullable = false, unique = true, updatable = false, columnDefinition = "BINARY(16)")
    private UUID externalUuid;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "exchange_id", nullable = false)
    private ExchangeEntity exchange;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "instrument_id", nullable = false)
    private InstrumentEntity instrument;

    @Column(name = "exchange_symbol", nullable = false, length = 48)
    private String exchangeSymbol;

    @Enumerated(EnumType.STRING)
    @Column(name = "contract_type", nullable = false, columnDefinition = "ENUM('LINEAR','INVERSE','OTHER_SUPPORTED')")
    private ContractType contractType;

    @Column(name = "pnl_formula_code", nullable = false, length = 48)
    private String pnlFormulaCode = "STANDARD";

    @Column(name = "base_currency", nullable = false, length = 16)
    private String baseCurrency;

    @Column(name = "quote_currency", nullable = false, length = 16)
    private String quoteCurrency;

    @Column(name = "price_denomination", nullable = false, length = 16)
    private String priceDenomination;

    @Column(name = "settlement_currency", nullable = false, length = 16)
    private String settlementCurrency;

    @Column(name = "fee_denomination", nullable = false, length = 16)
    private String feeDenomination;

    @Column(name = "funding_denomination", nullable = false, length = 16)
    private String fundingDenomination;

    @Column(name = "contract_multiplier", nullable = false, precision = 28, scale = 12)
    private BigDecimal contractMultiplier;

    @Column(name = "tick_size", nullable = false, precision = 24, scale = 8)
    private BigDecimal tickSize;

    @Column(name = "lot_size", nullable = false, precision = 28, scale = 12)
    private BigDecimal lotSize;

    @Column(name = "min_order_qty", nullable = false, precision = 28, scale = 12)
    private BigDecimal minOrderQty;

    @Column(name = "initial_margin_rate", nullable = false, precision = 10, scale = 6)
    private BigDecimal initialMarginRate;

    @Column(name = "maintenance_margin_rate", nullable = false, precision = 10, scale = 6)
    private BigDecimal maintenanceMarginRate;

    @Column(name = "max_exchange_leverage", nullable = false, precision = 10, scale = 4)
    private BigDecimal maxExchangeLeverage;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "supported_order_types_json", nullable = false, columnDefinition = "JSON")
    private String supportedOrderTypesJson;

    @Column(name = "supports_conditional_stop", nullable = false)
    private Boolean supportsConditionalStop;

    @Column(name = "supports_reduce_only", nullable = false)
    private Boolean supportsReduceOnly;

    @Column(name = "spec_verified", nullable = false)
    private Boolean specVerified = Boolean.FALSE;

    @Column(name = "exchange_product_id")
    private Long exchangeProductId;

    @Column(name = "product_state", length = 32)
    private String productState;

    @Column(name = "trading_status", length = 32)
    private String tradingStatus;

    @Column(name = "last_synced_at_utc")
    private Instant lastSyncedAtUtc;

    @Column(name = "effective_from_utc", nullable = false)
    private Instant effectiveFromUtc;

    @Column(name = "effective_to_utc")
    private Instant effectiveToUtc;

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
        if (this.pnlFormulaCode == null) {
            this.pnlFormulaCode = "STANDARD";
        }
        if (this.specVerified == null) {
            this.specVerified = Boolean.FALSE;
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

    public ExchangeEntity getExchange() {
        return exchange;
    }

    public void setExchange(ExchangeEntity exchange) {
        this.exchange = exchange;
    }

    public InstrumentEntity getInstrument() {
        return instrument;
    }

    public void setInstrument(InstrumentEntity instrument) {
        this.instrument = instrument;
    }

    public String getExchangeSymbol() {
        return exchangeSymbol;
    }

    public void setExchangeSymbol(String exchangeSymbol) {
        this.exchangeSymbol = exchangeSymbol;
    }

    public ContractType getContractType() {
        return contractType;
    }

    public void setContractType(ContractType contractType) {
        this.contractType = contractType;
    }

    public String getPnlFormulaCode() {
        return pnlFormulaCode;
    }

    public void setPnlFormulaCode(String pnlFormulaCode) {
        this.pnlFormulaCode = pnlFormulaCode;
    }

    public String getBaseCurrency() {
        return baseCurrency;
    }

    public void setBaseCurrency(String baseCurrency) {
        this.baseCurrency = baseCurrency;
    }

    public String getQuoteCurrency() {
        return quoteCurrency;
    }

    public void setQuoteCurrency(String quoteCurrency) {
        this.quoteCurrency = quoteCurrency;
    }

    public String getPriceDenomination() {
        return priceDenomination;
    }

    public void setPriceDenomination(String priceDenomination) {
        this.priceDenomination = priceDenomination;
    }

    public String getSettlementCurrency() {
        return settlementCurrency;
    }

    public void setSettlementCurrency(String settlementCurrency) {
        this.settlementCurrency = settlementCurrency;
    }

    public String getFeeDenomination() {
        return feeDenomination;
    }

    public void setFeeDenomination(String feeDenomination) {
        this.feeDenomination = feeDenomination;
    }

    public String getFundingDenomination() {
        return fundingDenomination;
    }

    public void setFundingDenomination(String fundingDenomination) {
        this.fundingDenomination = fundingDenomination;
    }

    public BigDecimal getContractMultiplier() {
        return contractMultiplier;
    }

    public void setContractMultiplier(BigDecimal contractMultiplier) {
        this.contractMultiplier = contractMultiplier;
    }

    public BigDecimal getTickSize() {
        return tickSize;
    }

    public void setTickSize(BigDecimal tickSize) {
        this.tickSize = tickSize;
    }

    public BigDecimal getLotSize() {
        return lotSize;
    }

    public void setLotSize(BigDecimal lotSize) {
        this.lotSize = lotSize;
    }

    public BigDecimal getMinOrderQty() {
        return minOrderQty;
    }

    public void setMinOrderQty(BigDecimal minOrderQty) {
        this.minOrderQty = minOrderQty;
    }

    public BigDecimal getInitialMarginRate() {
        return initialMarginRate;
    }

    public void setInitialMarginRate(BigDecimal initialMarginRate) {
        this.initialMarginRate = initialMarginRate;
    }

    public BigDecimal getMaintenanceMarginRate() {
        return maintenanceMarginRate;
    }

    public void setMaintenanceMarginRate(BigDecimal maintenanceMarginRate) {
        this.maintenanceMarginRate = maintenanceMarginRate;
    }

    public BigDecimal getMaxExchangeLeverage() {
        return maxExchangeLeverage;
    }

    public void setMaxExchangeLeverage(BigDecimal maxExchangeLeverage) {
        this.maxExchangeLeverage = maxExchangeLeverage;
    }

    public String getSupportedOrderTypesJson() {
        return supportedOrderTypesJson;
    }

    public void setSupportedOrderTypesJson(String supportedOrderTypesJson) {
        this.supportedOrderTypesJson = supportedOrderTypesJson;
    }

    public Boolean getSupportsConditionalStop() {
        return supportsConditionalStop;
    }

    public void setSupportsConditionalStop(Boolean supportsConditionalStop) {
        this.supportsConditionalStop = supportsConditionalStop;
    }

    public Boolean getSupportsReduceOnly() {
        return supportsReduceOnly;
    }

    public void setSupportsReduceOnly(Boolean supportsReduceOnly) {
        this.supportsReduceOnly = supportsReduceOnly;
    }

    public Boolean getSpecVerified() {
        return specVerified;
    }

    public void setSpecVerified(Boolean specVerified) {
        this.specVerified = specVerified;
    }

    public Long getExchangeProductId() {
        return exchangeProductId;
    }

    public void setExchangeProductId(Long exchangeProductId) {
        this.exchangeProductId = exchangeProductId;
    }

    public String getProductState() {
        return productState;
    }

    public void setProductState(String productState) {
        this.productState = productState;
    }

    public String getTradingStatus() {
        return tradingStatus;
    }

    public void setTradingStatus(String tradingStatus) {
        this.tradingStatus = tradingStatus;
    }

    public Instant getLastSyncedAtUtc() {
        return lastSyncedAtUtc;
    }

    public void setLastSyncedAtUtc(Instant lastSyncedAtUtc) {
        this.lastSyncedAtUtc = lastSyncedAtUtc;
    }

    public Instant getEffectiveFromUtc() {
        return effectiveFromUtc;
    }

    public void setEffectiveFromUtc(Instant effectiveFromUtc) {
        this.effectiveFromUtc = effectiveFromUtc;
    }

    public Instant getEffectiveToUtc() {
        return effectiveToUtc;
    }

    public void setEffectiveToUtc(Instant effectiveToUtc) {
        this.effectiveToUtc = effectiveToUtc;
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
        ExchangeContractSpecEntity that = (ExchangeContractSpecEntity) o;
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
        return "ExchangeContractSpecEntity{id=" + id + ", exchangeSymbol='" + exchangeSymbol
            + "', contractType=" + contractType + ", specVerified=" + specVerified + "}";
    }
}
