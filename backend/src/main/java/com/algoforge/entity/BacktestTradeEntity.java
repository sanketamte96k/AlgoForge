package com.algoforge.entity;

import com.algoforge.enums.ContractType;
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
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import org.hibernate.proxy.HibernateProxy;

@Entity
@Table(name = "backtest_trades")
public class BacktestTradeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "backtest_run_id", nullable = false, updatable = false)
    private BacktestRunEntity backtestRun;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "instrument_id", nullable = false, updatable = false)
    private InstrumentEntity instrument;

    @Column(name = "trade_seq", nullable = false, updatable = false)
    private Integer tradeSeq;

    @Enumerated(EnumType.STRING)
    @Column(name = "side", nullable = false, updatable = false, columnDefinition = "ENUM('LONG','SHORT')")
    private TradeSide side;

    @Enumerated(EnumType.STRING)
    @Column(name = "contract_type", nullable = false, updatable = false, columnDefinition = "ENUM('LINEAR','INVERSE','OTHER_SUPPORTED')")
    private ContractType contractType;

    @Column(name = "settlement_currency", nullable = false, updatable = false, length = 16)
    private String settlementCurrency;

    @Column(name = "entry_time_utc", nullable = false, updatable = false)
    private Instant entryTimeUtc;

    @Column(name = "exit_time_utc", nullable = false, updatable = false)
    private Instant exitTimeUtc;

    @Column(name = "entry_price", nullable = false, updatable = false, precision = 24, scale = 8)
    private BigDecimal entryPrice;

    @Column(name = "exit_price", nullable = false, updatable = false, precision = 24, scale = 8)
    private BigDecimal exitPrice;

    @Column(name = "quantity", nullable = false, updatable = false, precision = 28, scale = 12)
    private BigDecimal quantity;

    @Column(name = "gross_pnl", nullable = false, updatable = false, precision = 24, scale = 8)
    private BigDecimal grossPnl;

    @Column(name = "fee_cost", nullable = false, updatable = false, precision = 24, scale = 8)
    private BigDecimal feeCost;

    @Column(name = "funding_cost", nullable = false, updatable = false, precision = 24, scale = 8)
    private BigDecimal fundingCost;

    @Column(name = "analytical_slippage_vs_req", nullable = false, updatable = false, precision = 24, scale = 8)
    private BigDecimal analyticalSlippageVsReq = BigDecimal.ZERO;

    @Column(name = "net_pnl", nullable = false, updatable = false, precision = 24, scale = 8)
    private BigDecimal netPnl;

    @Column(name = "exit_reason", nullable = false, updatable = false, length = 64)
    private String exitReason;

    @Column(name = "created_at_utc", nullable = false, updatable = false)
    private Instant createdAtUtc;

    @PrePersist
    protected void onCreate() {
        if (this.analyticalSlippageVsReq == null) {
            this.analyticalSlippageVsReq = BigDecimal.ZERO;
        }
        if (this.createdAtUtc == null) {
            this.createdAtUtc = Instant.now();
        }
    }

    public Long getId() {
        return id;
    }

    public BacktestRunEntity getBacktestRun() {
        return backtestRun;
    }

    public void setBacktestRun(BacktestRunEntity backtestRun) {
        this.backtestRun = backtestRun;
    }

    public InstrumentEntity getInstrument() {
        return instrument;
    }

    public void setInstrument(InstrumentEntity instrument) {
        this.instrument = instrument;
    }

    public Integer getTradeSeq() {
        return tradeSeq;
    }

    public void setTradeSeq(Integer tradeSeq) {
        this.tradeSeq = tradeSeq;
    }

    public TradeSide getSide() {
        return side;
    }

    public void setSide(TradeSide side) {
        this.side = side;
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

    public Instant getEntryTimeUtc() {
        return entryTimeUtc;
    }

    public void setEntryTimeUtc(Instant entryTimeUtc) {
        this.entryTimeUtc = entryTimeUtc;
    }

    public Instant getExitTimeUtc() {
        return exitTimeUtc;
    }

    public void setExitTimeUtc(Instant exitTimeUtc) {
        this.exitTimeUtc = exitTimeUtc;
    }

    public BigDecimal getEntryPrice() {
        return entryPrice;
    }

    public void setEntryPrice(BigDecimal entryPrice) {
        this.entryPrice = entryPrice;
    }

    public BigDecimal getExitPrice() {
        return exitPrice;
    }

    public void setExitPrice(BigDecimal exitPrice) {
        this.exitPrice = exitPrice;
    }

    public BigDecimal getQuantity() {
        return quantity;
    }

    public void setQuantity(BigDecimal quantity) {
        this.quantity = quantity;
    }

    public BigDecimal getGrossPnl() {
        return grossPnl;
    }

    public void setGrossPnl(BigDecimal grossPnl) {
        this.grossPnl = grossPnl;
    }

    public BigDecimal getFeeCost() {
        return feeCost;
    }

    public void setFeeCost(BigDecimal feeCost) {
        this.feeCost = feeCost;
    }

    public BigDecimal getFundingCost() {
        return fundingCost;
    }

    public void setFundingCost(BigDecimal fundingCost) {
        this.fundingCost = fundingCost;
    }

    public BigDecimal getAnalyticalSlippageVsReq() {
        return analyticalSlippageVsReq;
    }

    public void setAnalyticalSlippageVsReq(BigDecimal analyticalSlippageVsReq) {
        this.analyticalSlippageVsReq = analyticalSlippageVsReq;
    }

    public BigDecimal getNetPnl() {
        return netPnl;
    }

    public void setNetPnl(BigDecimal netPnl) {
        this.netPnl = netPnl;
    }

    public String getExitReason() {
        return exitReason;
    }

    public void setExitReason(String exitReason) {
        this.exitReason = exitReason;
    }

    public Instant getCreatedAtUtc() {
        return createdAtUtc;
    }

    @Override
    public final boolean equals(Object o) {
        if (this == o) return true;
        if (o == null) return false;
        Class<?> oClass = o instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : o.getClass();
        Class<?> thisClass = this instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : this.getClass();
        if (thisClass != oClass) return false;
        BacktestTradeEntity that = (BacktestTradeEntity) o;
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
        return "BacktestTradeEntity{id=" + id + ", tradeSeq=" + tradeSeq + ", side=" + side + ", netPnl=" + netPnl + "}";
    }
}
