package com.algoforge.entity;

import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.enums.ContractType;
import com.algoforge.enums.LivePositionStatus;
import com.algoforge.enums.TradeSide;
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
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.proxy.HibernateProxy;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "positions")
public class PositionEntity {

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
    @JoinColumn(name = "strategy_version_id", nullable = false, updatable = false)
    private StrategyVersionEntity strategyVersion;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "exchange_account_id", nullable = false, updatable = false)
    private ExchangeAccountEntity exchangeAccount;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "instrument_id", nullable = false, updatable = false)
    private InstrumentEntity instrument;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "portfolio_id", nullable = false, updatable = false)
    private PortfolioEntity portfolio;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "exchange_contract_spec_id", nullable = false, updatable = false)
    private ExchangeContractSpecEntity exchangeContractSpec;

    @Enumerated(EnumType.STRING)
    @Column(name = "direction", nullable = false, updatable = false, columnDefinition = "ENUM('LONG','SHORT')")
    private TradeSide direction;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, columnDefinition = "ENUM('OPEN','CLOSING','CLOSED','RECONCILING')")
    private LivePositionStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "contract_type", nullable = false, updatable = false, columnDefinition = "ENUM('LINEAR','INVERSE','OTHER_SUPPORTED')")
    private ContractType contractType;

    @Column(name = "settlement_currency", nullable = false, updatable = false, length = 16)
    private String settlementCurrency;

    @Column(name = "contract_multiplier", nullable = false, updatable = false, precision = 28, scale = 12)
    private BigDecimal contractMultiplier;

    @Column(name = "open_quantity", nullable = false, precision = 28, scale = 12)
    private BigDecimal openQuantity;

    @Column(name = "avg_entry_price", nullable = false, precision = 24, scale = 8)
    private BigDecimal avgEntryPrice;

    @Column(name = "current_mark_price", nullable = false, precision = 24, scale = 8)
    private BigDecimal currentMarkPrice;

    @Column(name = "effective_leverage", nullable = false, precision = 10, scale = 4)
    private BigDecimal effectiveLeverage;

    @Column(name = "liquidation_price_est", precision = 24, scale = 8)
    private BigDecimal liquidationPriceEst;

    @Column(name = "realized_gross_pnl", nullable = false, precision = 24, scale = 8)
    private BigDecimal realizedGrossPnl = BigDecimal.ZERO;

    @Column(name = "unrealized_gross_pnl", nullable = false, precision = 24, scale = 8)
    private BigDecimal unrealizedGrossPnl = BigDecimal.ZERO;

    @Column(name = "posted_fees_settlement", nullable = false, precision = 24, scale = 8)
    private BigDecimal postedFeesSettlement = BigDecimal.ZERO;

    @Column(name = "posted_funding_signed_settlement", nullable = false, precision = 24, scale = 8)
    private BigDecimal postedFundingSignedSettlement = BigDecimal.ZERO;

    @Column(name = "accrued_unposted_funding", nullable = false, precision = 24, scale = 8)
    private BigDecimal accruedUnpostedFunding = BigDecimal.ZERO;

    @Column(name = "analytical_slippage_vs_req", nullable = false, precision = 24, scale = 8)
    private BigDecimal analyticalSlippageVsReq = BigDecimal.ZERO;

    @Column(name = "net_pnl_cumulative", nullable = false, precision = 24, scale = 8)
    private BigDecimal netPnlCumulative = BigDecimal.ZERO;

    @Column(name = "opened_at_utc", nullable = false, updatable = false)
    private Instant openedAtUtc;

    @Column(name = "closed_at_utc")
    private Instant closedAtUtc;

    @Version
    @Column(name = "version", nullable = false)
    private Long version = 0L;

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
        if (this.realizedGrossPnl == null) {
            this.realizedGrossPnl = BigDecimal.ZERO;
        }
        if (this.unrealizedGrossPnl == null) {
            this.unrealizedGrossPnl = BigDecimal.ZERO;
        }
        if (this.postedFeesSettlement == null) {
            this.postedFeesSettlement = BigDecimal.ZERO;
        }
        if (this.postedFundingSignedSettlement == null) {
            this.postedFundingSignedSettlement = BigDecimal.ZERO;
        }
        if (this.accruedUnpostedFunding == null) {
            this.accruedUnpostedFunding = BigDecimal.ZERO;
        }
        if (this.analyticalSlippageVsReq == null) {
            this.analyticalSlippageVsReq = BigDecimal.ZERO;
        }
        if (this.netPnlCumulative == null) {
            this.netPnlCumulative = BigDecimal.ZERO;
        }
        if (this.openedAtUtc == null) {
            this.openedAtUtc = now;
        }
        if (this.version == null) {
            this.version = 0L;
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

    public TradingSessionEntity getTradingSession() {
        return tradingSession;
    }

    public void setTradingSession(TradingSessionEntity tradingSession) {
        this.tradingSession = tradingSession;
    }

    public StrategyVersionEntity getStrategyVersion() {
        return strategyVersion;
    }

    public void setStrategyVersion(StrategyVersionEntity strategyVersion) {
        this.strategyVersion = strategyVersion;
    }

    public ExchangeAccountEntity getExchangeAccount() {
        return exchangeAccount;
    }

    public void setExchangeAccount(ExchangeAccountEntity exchangeAccount) {
        this.exchangeAccount = exchangeAccount;
    }

    public InstrumentEntity getInstrument() {
        return instrument;
    }

    public void setInstrument(InstrumentEntity instrument) {
        this.instrument = instrument;
    }

    public PortfolioEntity getPortfolio() {
        return portfolio;
    }

    public void setPortfolio(PortfolioEntity portfolio) {
        this.portfolio = portfolio;
    }

    public ExchangeContractSpecEntity getExchangeContractSpec() {
        return exchangeContractSpec;
    }

    public void setExchangeContractSpec(ExchangeContractSpecEntity exchangeContractSpec) {
        this.exchangeContractSpec = exchangeContractSpec;
    }

    public TradeSide getDirection() {
        return direction;
    }

    public void setDirection(TradeSide direction) {
        this.direction = direction;
    }

    public LivePositionStatus getStatus() {
        return status;
    }

    public void setStatus(LivePositionStatus status) {
        this.status = status;
    }

    public ContractType getContractType() {
        return contractType;
    }

    public void setContractType(ContractType contractType) {
        this.contractType = contractType;
    }

    public String getSettlementCurrency() {
        return settlementCurrency;
    }

    public void setSettlementCurrency(String settlementCurrency) {
        this.settlementCurrency = settlementCurrency;
    }

    public BigDecimal getContractMultiplier() {
        return contractMultiplier;
    }

    public void setContractMultiplier(BigDecimal contractMultiplier) {
        this.contractMultiplier = contractMultiplier;
    }

    public BigDecimal getOpenQuantity() {
        return openQuantity;
    }

    public void setOpenQuantity(BigDecimal openQuantity) {
        this.openQuantity = openQuantity;
    }

    public BigDecimal getAvgEntryPrice() {
        return avgEntryPrice;
    }

    public void setAvgEntryPrice(BigDecimal avgEntryPrice) {
        this.avgEntryPrice = avgEntryPrice;
    }

    public BigDecimal getCurrentMarkPrice() {
        return currentMarkPrice;
    }

    public void setCurrentMarkPrice(BigDecimal currentMarkPrice) {
        this.currentMarkPrice = currentMarkPrice;
    }

    public BigDecimal getEffectiveLeverage() {
        return effectiveLeverage;
    }

    public void setEffectiveLeverage(BigDecimal effectiveLeverage) {
        this.effectiveLeverage = effectiveLeverage;
    }

    public BigDecimal getLiquidationPriceEst() {
        return liquidationPriceEst;
    }

    public void setLiquidationPriceEst(BigDecimal liquidationPriceEst) {
        this.liquidationPriceEst = liquidationPriceEst;
    }

    public BigDecimal getRealizedGrossPnl() {
        return realizedGrossPnl;
    }

    public void setRealizedGrossPnl(BigDecimal realizedGrossPnl) {
        this.realizedGrossPnl = realizedGrossPnl;
    }

    public BigDecimal getUnrealizedGrossPnl() {
        return unrealizedGrossPnl;
    }

    public void setUnrealizedGrossPnl(BigDecimal unrealizedGrossPnl) {
        this.unrealizedGrossPnl = unrealizedGrossPnl;
    }

    public BigDecimal getPostedFeesSettlement() {
        return postedFeesSettlement;
    }

    public void setPostedFeesSettlement(BigDecimal postedFeesSettlement) {
        this.postedFeesSettlement = postedFeesSettlement;
    }

    public BigDecimal getPostedFundingSignedSettlement() {
        return postedFundingSignedSettlement;
    }

    public void setPostedFundingSignedSettlement(BigDecimal postedFundingSignedSettlement) {
        this.postedFundingSignedSettlement = postedFundingSignedSettlement;
    }

    public BigDecimal getAccruedUnpostedFunding() {
        return accruedUnpostedFunding;
    }

    public void setAccruedUnpostedFunding(BigDecimal accruedUnpostedFunding) {
        this.accruedUnpostedFunding = accruedUnpostedFunding;
    }

    public BigDecimal getAnalyticalSlippageVsReq() {
        return analyticalSlippageVsReq;
    }

    public void setAnalyticalSlippageVsReq(BigDecimal analyticalSlippageVsReq) {
        this.analyticalSlippageVsReq = analyticalSlippageVsReq;
    }

    public BigDecimal getNetPnlCumulative() {
        return netPnlCumulative;
    }

    public void setNetPnlCumulative(BigDecimal netPnlCumulative) {
        this.netPnlCumulative = netPnlCumulative;
    }

    public Instant getOpenedAtUtc() {
        return openedAtUtc;
    }

    public void setOpenedAtUtc(Instant openedAtUtc) {
        this.openedAtUtc = openedAtUtc;
    }

    public Instant getClosedAtUtc() {
        return closedAtUtc;
    }

    public void setClosedAtUtc(Instant closedAtUtc) {
        this.closedAtUtc = closedAtUtc;
    }

    public Long getVersion() {
        return version;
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
        PositionEntity that = (PositionEntity) o;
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
        return "PositionEntity{id=" + id + ", direction=" + direction + ", status=" + status + ", openQuantity=" + openQuantity + "}";
    }
}
