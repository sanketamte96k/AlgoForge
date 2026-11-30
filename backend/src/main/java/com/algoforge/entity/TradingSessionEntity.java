package com.algoforge.entity;

import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.enums.LiveSessionStatus;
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
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.proxy.HibernateProxy;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "trading_sessions")
public class TradingSessionEntity {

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
    @JoinColumn(name = "exchange_account_id", nullable = false, updatable = false)
    private ExchangeAccountEntity exchangeAccount;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "risk_configuration_id", nullable = false)
    private RiskConfigurationEntity riskConfiguration;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "portfolio_id", nullable = false, updatable = false)
    private PortfolioEntity portfolio;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "strategy_deployment_record_id", nullable = false, updatable = false)
    private StrategyDeploymentRecordEntity strategyDeploymentRecord;

    @Enumerated(EnumType.STRING)
    @Column(
        name = "session_status",
        nullable = false,
        columnDefinition = "ENUM('READY','ACTIVE','PAUSED','HALTED','DISCONNECTED_HALT','STOPPED')"
    )
    private LiveSessionStatus sessionStatus = LiveSessionStatus.READY;

    @Column(name = "started_at_utc")
    private Instant startedAtUtc;

    @Column(name = "stopped_at_utc")
    private Instant stoppedAtUtc;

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
        if (this.sessionStatus == null) {
            this.sessionStatus = LiveSessionStatus.READY;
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

    public ExchangeAccountEntity getExchangeAccount() {
        return exchangeAccount;
    }

    public void setExchangeAccount(ExchangeAccountEntity exchangeAccount) {
        this.exchangeAccount = exchangeAccount;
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

    public StrategyDeploymentRecordEntity getStrategyDeploymentRecord() {
        return strategyDeploymentRecord;
    }

    public void setStrategyDeploymentRecord(StrategyDeploymentRecordEntity strategyDeploymentRecord) {
        this.strategyDeploymentRecord = strategyDeploymentRecord;
    }

    public LiveSessionStatus getSessionStatus() {
        return sessionStatus;
    }

    public void setSessionStatus(LiveSessionStatus sessionStatus) {
        this.sessionStatus = sessionStatus;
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
        TradingSessionEntity that = (TradingSessionEntity) o;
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
        return "TradingSessionEntity{id=" + id + ", sessionStatus=" + sessionStatus + "}";
    }
}
