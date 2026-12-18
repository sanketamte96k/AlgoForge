package com.algoforge.entity;

import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.enums.PaperSessionStatus;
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
@Table(name = "paper_trading_sessions")
public class PaperTradingSessionEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @JdbcTypeCode(SqlTypes.BINARY)
    @Column(name = "external_uuid", nullable = false, unique = true, updatable = false, columnDefinition = "BINARY(16)")
    private UUID externalUuid;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    private UserEntity user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "strategy_version_id", nullable = false, updatable = false)
    private StrategyVersionEntity strategyVersion;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "risk_configuration_id", nullable = false)
    private RiskConfigurationEntity riskConfiguration;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "portfolio_id", nullable = false, updatable = false)
    private PortfolioEntity portfolio;

    @Enumerated(EnumType.STRING)
    @Column(
        name = "session_status",
        nullable = false,
        columnDefinition = "ENUM('RUNNING','PAUSED','STOPPED','HALTED_BY_RISK')"
    )
    private PaperSessionStatus sessionStatus;

    @Column(name = "leverage", nullable = false, precision = 10, scale = 4)
    private BigDecimal leverage;

    @Column(name = "risk_per_trade_pct", nullable = false, precision = 10, scale = 4)
    private BigDecimal riskPerTradePct;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "config_snapshot_json", updatable = false, columnDefinition = "JSON")
    private String configSnapshotJson;

    @Column(name = "started_at_utc", nullable = false, updatable = false)
    private Instant startedAtUtc;

    @Column(name = "stopped_at_utc")
    private Instant stoppedAtUtc;

    @Column(name = "halt_reason", length = 500)
    private String haltReason;

    @Column(name = "recovery_count", nullable = false)
    private Integer recoveryCount = 0;

    @Column(name = "last_recovered_at_utc")
    private Instant lastRecoveredAtUtc;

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
        if (this.startedAtUtc == null) {
            this.startedAtUtc = now;
        }
        if (this.createdAtUtc == null) {
            this.createdAtUtc = now;
        }
        if (this.recoveryCount == null) {
            this.recoveryCount = 0;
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

    public UserEntity getUser() {
        return user;
    }

    public void setUser(UserEntity user) {
        this.user = user;
    }

    public StrategyVersionEntity getStrategyVersion() {
        return strategyVersion;
    }

    public void setStrategyVersion(StrategyVersionEntity strategyVersion) {
        this.strategyVersion = strategyVersion;
    }

    public RiskConfigurationEntity getRiskConfiguration() {
        return riskConfiguration;
    }

    public void setRiskConfiguration(RiskConfigurationEntity riskConfiguration) {
        this.riskConfiguration = riskConfiguration;
    }

    public PortfolioEntity getPortfolio() {
        return portfolio;
    }

    public void setPortfolio(PortfolioEntity portfolio) {
        this.portfolio = portfolio;
    }

    public PaperSessionStatus getSessionStatus() {
        return sessionStatus;
    }

    public void setSessionStatus(PaperSessionStatus sessionStatus) {
        this.sessionStatus = sessionStatus;
    }

    public BigDecimal getLeverage() {
        return leverage;
    }

    public void setLeverage(BigDecimal leverage) {
        this.leverage = leverage;
    }

    public BigDecimal getRiskPerTradePct() {
        return riskPerTradePct;
    }

    public void setRiskPerTradePct(BigDecimal riskPerTradePct) {
        this.riskPerTradePct = riskPerTradePct;
    }

    public Instant getStartedAtUtc() {
        return startedAtUtc;
    }

    public void setStartedAtUtc(Instant startedAtUtc) {
        this.startedAtUtc = startedAtUtc;
    }

    public Instant getStoppedAtUtc() {
        return stoppedAtUtc;
    }

    public void setStoppedAtUtc(Instant stoppedAtUtc) {
        this.stoppedAtUtc = stoppedAtUtc;
    }

    public String getConfigSnapshotJson() {
        return configSnapshotJson;
    }

    public void setConfigSnapshotJson(String configSnapshotJson) {
        this.configSnapshotJson = configSnapshotJson;
    }

    public String getHaltReason() {
        return haltReason;
    }

    public void setHaltReason(String haltReason) {
        this.haltReason = haltReason;
    }

    public Integer getRecoveryCount() {
        return recoveryCount;
    }

    public void setRecoveryCount(Integer recoveryCount) {
        this.recoveryCount = recoveryCount;
    }

    public Instant getLastRecoveredAtUtc() {
        return lastRecoveredAtUtc;
    }

    public void setLastRecoveredAtUtc(Instant lastRecoveredAtUtc) {
        this.lastRecoveredAtUtc = lastRecoveredAtUtc;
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
        PaperTradingSessionEntity that = (PaperTradingSessionEntity) o;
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
        return "PaperTradingSessionEntity{id=" + id + ", sessionStatus=" + sessionStatus + ", leverage=" + leverage + "}";
    }
}
