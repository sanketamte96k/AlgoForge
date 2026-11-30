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
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalTime;
import java.util.Objects;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.proxy.HibernateProxy;
import org.hibernate.type.SqlTypes;

@Entity
@Table(
    name = "risk_configurations",
    uniqueConstraints = @UniqueConstraint(name = "uq_rc_profile_ver", columnNames = {"risk_profile_id", "config_version"})
)
public class RiskConfigurationEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @JdbcTypeCode(SqlTypes.BINARY)
    @Column(name = "external_uuid", nullable = false, unique = true, updatable = false, columnDefinition = "BINARY(16)")
    private UUID externalUuid;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "risk_profile_id", nullable = false, updatable = false)
    private RiskProfileEntity riskProfile;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "updated_by_user_id", nullable = false)
    private UserEntity updatedByUser;

    @Column(name = "config_version", nullable = false, updatable = false)
    private Integer configVersion;

    @Column(name = "is_active", nullable = false)
    private Boolean isActive = Boolean.TRUE;

    @Column(name = "trading_day_timezone", nullable = false, length = 32)
    private String tradingDayTimezone = "Asia/Kolkata";

    @Column(name = "daily_cutoff_local_time", nullable = false)
    private LocalTime dailyCutoffLocalTime = LocalTime.MIDNIGHT;

    @Column(name = "risk_per_trade_pct", nullable = false, precision = 10, scale = 4)
    private BigDecimal riskPerTradePct;

    @Column(name = "max_leverage", nullable = false, precision = 10, scale = 4)
    private BigDecimal maxLeverage;

    @Column(name = "dynamic_leverage_enabled", nullable = false)
    private Boolean dynamicLeverageEnabled = Boolean.TRUE;

    @Column(name = "daily_loss_limit_pct", nullable = false, precision = 10, scale = 4)
    private BigDecimal dailyLossLimitPct;

    @Column(name = "emergency_loss_limit_pct", nullable = false, precision = 10, scale = 4)
    private BigDecimal emergencyLossLimitPct;

    @Column(name = "max_portfolio_drawdown_pct", nullable = false, precision = 10, scale = 4)
    private BigDecimal maxPortfolioDrawdownPct;

    @Column(name = "max_margin_utilization_pct", nullable = false, precision = 10, scale = 4)
    private BigDecimal maxMarginUtilizationPct;

    @Column(name = "min_liquidation_buffer_pct", nullable = false, precision = 10, scale = 4)
    private BigDecimal minLiquidationBufferPct;

    @Column(name = "correlation_threshold", nullable = false, precision = 10, scale = 4)
    private BigDecimal correlationThreshold = new BigDecimal("0.7000");

    @Column(name = "max_correlated_exposure_pct", nullable = false, precision = 10, scale = 4)
    private BigDecimal maxCorrelatedExposurePct;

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
        if (this.isActive == null) {
            this.isActive = Boolean.TRUE;
        }
        if (this.tradingDayTimezone == null) {
            this.tradingDayTimezone = "Asia/Kolkata";
        }
        if (this.dailyCutoffLocalTime == null) {
            this.dailyCutoffLocalTime = LocalTime.MIDNIGHT;
        }
        if (this.dynamicLeverageEnabled == null) {
            this.dynamicLeverageEnabled = Boolean.TRUE;
        }
        if (this.correlationThreshold == null) {
            this.correlationThreshold = new BigDecimal("0.7000");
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

    public RiskProfileEntity getRiskProfile() {
        return riskProfile;
    }

    public void setRiskProfile(RiskProfileEntity riskProfile) {
        this.riskProfile = riskProfile;
    }

    public UserEntity getUpdatedByUser() {
        return updatedByUser;
    }

    public void setUpdatedByUser(UserEntity updatedByUser) {
        this.updatedByUser = updatedByUser;
    }

    public Integer getConfigVersion() {
        return configVersion;
    }

    public void setConfigVersion(Integer configVersion) {
        this.configVersion = configVersion;
    }

    public Boolean getIsActive() {
        return isActive;
    }

    public void setIsActive(Boolean isActive) {
        this.isActive = isActive;
    }

    public String getTradingDayTimezone() {
        return tradingDayTimezone;
    }

    public void setTradingDayTimezone(String tradingDayTimezone) {
        this.tradingDayTimezone = tradingDayTimezone;
    }

    public LocalTime getDailyCutoffLocalTime() {
        return dailyCutoffLocalTime;
    }

    public void setDailyCutoffLocalTime(LocalTime dailyCutoffLocalTime) {
        this.dailyCutoffLocalTime = dailyCutoffLocalTime;
    }

    public BigDecimal getRiskPerTradePct() {
        return riskPerTradePct;
    }

    public void setRiskPerTradePct(BigDecimal riskPerTradePct) {
        this.riskPerTradePct = riskPerTradePct;
    }

    public BigDecimal getMaxLeverage() {
        return maxLeverage;
    }

    public void setMaxLeverage(BigDecimal maxLeverage) {
        this.maxLeverage = maxLeverage;
    }

    public Boolean getDynamicLeverageEnabled() {
        return dynamicLeverageEnabled;
    }

    public void setDynamicLeverageEnabled(Boolean dynamicLeverageEnabled) {
        this.dynamicLeverageEnabled = dynamicLeverageEnabled;
    }

    public BigDecimal getDailyLossLimitPct() {
        return dailyLossLimitPct;
    }

    public void setDailyLossLimitPct(BigDecimal dailyLossLimitPct) {
        this.dailyLossLimitPct = dailyLossLimitPct;
    }

    public BigDecimal getEmergencyLossLimitPct() {
        return emergencyLossLimitPct;
    }

    public void setEmergencyLossLimitPct(BigDecimal emergencyLossLimitPct) {
        this.emergencyLossLimitPct = emergencyLossLimitPct;
    }

    public BigDecimal getMaxPortfolioDrawdownPct() {
        return maxPortfolioDrawdownPct;
    }

    public void setMaxPortfolioDrawdownPct(BigDecimal maxPortfolioDrawdownPct) {
        this.maxPortfolioDrawdownPct = maxPortfolioDrawdownPct;
    }

    public BigDecimal getMaxMarginUtilizationPct() {
        return maxMarginUtilizationPct;
    }

    public void setMaxMarginUtilizationPct(BigDecimal maxMarginUtilizationPct) {
        this.maxMarginUtilizationPct = maxMarginUtilizationPct;
    }

    public BigDecimal getMinLiquidationBufferPct() {
        return minLiquidationBufferPct;
    }

    public void setMinLiquidationBufferPct(BigDecimal minLiquidationBufferPct) {
        this.minLiquidationBufferPct = minLiquidationBufferPct;
    }

    public BigDecimal getCorrelationThreshold() {
        return correlationThreshold;
    }

    public void setCorrelationThreshold(BigDecimal correlationThreshold) {
        this.correlationThreshold = correlationThreshold;
    }

    public BigDecimal getMaxCorrelatedExposurePct() {
        return maxCorrelatedExposurePct;
    }

    public void setMaxCorrelatedExposurePct(BigDecimal maxCorrelatedExposurePct) {
        this.maxCorrelatedExposurePct = maxCorrelatedExposurePct;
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
        RiskConfigurationEntity that = (RiskConfigurationEntity) o;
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
        return "RiskConfigurationEntity{id=" + id + ", configVersion=" + configVersion + ", isActive=" + isActive + ", maxLeverage=" + maxLeverage + "}";
    }
}
