package com.algoforge.entity;

import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.enums.PositionStatus;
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
@Table(name = "paper_positions")
public class PaperPositionEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @JdbcTypeCode(SqlTypes.BINARY)
    @Column(name = "external_uuid", nullable = false, unique = true, updatable = false, columnDefinition = "BINARY(16)")
    private UUID externalUuid;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "paper_trading_session_id", nullable = false, updatable = false)
    private PaperTradingSessionEntity paperTradingSession;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "strategy_version_id", nullable = false, updatable = false)
    private StrategyVersionEntity strategyVersion;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "instrument_id", nullable = false, updatable = false)
    private InstrumentEntity instrument;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "portfolio_id", nullable = false, updatable = false)
    private PortfolioEntity portfolio;

    @Enumerated(EnumType.STRING)
    @Column(name = "direction", nullable = false, updatable = false, columnDefinition = "ENUM('LONG','SHORT')")
    private TradeSide direction;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, columnDefinition = "ENUM('OPEN','CLOSING','CLOSED')")
    private PositionStatus status;

    @Column(name = "settlement_currency", nullable = false, updatable = false, length = 16)
    private String settlementCurrency;

    @Column(name = "quantity", nullable = false, precision = 28, scale = 12)
    private BigDecimal quantity;

    @Column(name = "entry_price", nullable = false, precision = 24, scale = 8)
    private BigDecimal entryPrice;

    @Column(name = "mark_price", nullable = false, precision = 24, scale = 8)
    private BigDecimal markPrice;

    @Column(name = "exit_price", precision = 24, scale = 8)
    private BigDecimal exitPrice;

    @Column(name = "leverage", nullable = false, precision = 10, scale = 4)
    private BigDecimal leverage;

    @Column(name = "realized_gross_pnl", nullable = false, precision = 24, scale = 8)
    private BigDecimal realizedGrossPnl = BigDecimal.ZERO;

    @Column(name = "unrealized_gross_pnl", nullable = false, precision = 24, scale = 8)
    private BigDecimal unrealizedGrossPnl = BigDecimal.ZERO;

    @Column(name = "posted_fees", nullable = false, precision = 24, scale = 8)
    private BigDecimal postedFees = BigDecimal.ZERO;

    @Column(name = "posted_funding_signed", nullable = false, precision = 24, scale = 8)
    private BigDecimal postedFundingSigned = BigDecimal.ZERO;

    @Column(name = "accrued_unposted_funding", nullable = false, precision = 24, scale = 8)
    private BigDecimal accruedUnpostedFunding = BigDecimal.ZERO;

    @Column(name = "analytical_slippage_vs_req", nullable = false, precision = 24, scale = 8)
    private BigDecimal analyticalSlippageVsReq = BigDecimal.ZERO;

    @Column(name = "net_pnl_cumulative", nullable = false, precision = 24, scale = 8)
    private BigDecimal netPnlCumulative = BigDecimal.ZERO;

    @Column(name = "protective_stop_price", precision = 24, scale = 8)
    private BigDecimal protectiveStopPrice;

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
        if (this.postedFees == null) {
            this.postedFees = BigDecimal.ZERO;
        }
        if (this.postedFundingSigned == null) {
            this.postedFundingSigned = BigDecimal.ZERO;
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

    public PaperTradingSessionEntity getPaperTradingSession() {
        return paperTradingSession;
    }

    public void setPaperTradingSession(PaperTradingSessionEntity paperTradingSession) {
        this.paperTradingSession = paperTradingSession;
    }

    public StrategyVersionEntity getStrategyVersion() {
        return strategyVersion;
    }

    public void setStrategyVersion(StrategyVersionEntity strategyVersion) {
        this.strategyVersion = strategyVersion;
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

    public TradeSide getDirection() {
        return direction;
    }

    public void setDirection(TradeSide direction) {
        this.direction = direction;
    }

    public PositionStatus getStatus() {
        return status;
    }

    public void setStatus(PositionStatus status) {
        this.status = status;
    }

    public String getSettlementCurrency() {
        return settlementCurrency;
    }

    public void setSettlementCurrency(String settlementCurrency) {
        this.settlementCurrency = settlementCurrency;
    }

    public BigDecimal getQuantity() {
        return quantity;
    }

    public void setQuantity(BigDecimal quantity) {
        this.quantity = quantity;
    }

    public BigDecimal getEntryPrice() {
        return entryPrice;
    }

    public void setEntryPrice(BigDecimal entryPrice) {
        this.entryPrice = entryPrice;
    }

    public BigDecimal getMarkPrice() {
        return markPrice;
    }

    public void setMarkPrice(BigDecimal markPrice) {
        this.markPrice = markPrice;
    }

    public BigDecimal getExitPrice() {
        return exitPrice;
    }

    public void setExitPrice(BigDecimal exitPrice) {
        this.exitPrice = exitPrice;
    }

    public BigDecimal getLeverage() {
        return leverage;
    }

    public void setLeverage(BigDecimal leverage) {
        this.leverage = leverage;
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

    public BigDecimal getPostedFees() {
        return postedFees;
    }

    public void setPostedFees(BigDecimal postedFees) {
        this.postedFees = postedFees;
    }

    public BigDecimal getPostedFundingSigned() {
        return postedFundingSigned;
    }

    public void setPostedFundingSigned(BigDecimal postedFundingSigned) {
        this.postedFundingSigned = postedFundingSigned;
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

    public BigDecimal getProtectiveStopPrice() {
        return protectiveStopPrice;
    }

    public void setProtectiveStopPrice(BigDecimal protectiveStopPrice) {
        this.protectiveStopPrice = protectiveStopPrice;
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
        PaperPositionEntity that = (PaperPositionEntity) o;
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
        return "PaperPositionEntity{id=" + id + ", direction=" + direction + ", status=" + status + ", quantity=" + quantity + "}";
    }
}
