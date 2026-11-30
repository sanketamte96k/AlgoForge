package com.algoforge.entity;

import com.algoforge.common.persistence.StrategyTimeframeConverter;
import com.algoforge.enums.StrategyTimeframe;
import com.algoforge.enums.TimeframeRole;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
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
import org.hibernate.proxy.HibernateProxy;

@Entity
@Table(name = "strategy_timeframes")
public class StrategyTimeframeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "strategy_version_id", nullable = false)
    private StrategyVersionEntity strategyVersion;

    @Convert(converter = StrategyTimeframeConverter.class)
    @Column(name = "timeframe", nullable = false, columnDefinition = "ENUM('1m','5m','15m','30m','1h','4h','1d')")
    private StrategyTimeframe timeframe;

    @Enumerated(EnumType.STRING)
    @Column(name = "tf_role", nullable = false, columnDefinition = "ENUM('PRIMARY_EXECUTION','HTF_REGIME','LTF_TIMING')")
    private TimeframeRole tfRole;

    @Column(name = "lookback_bars", nullable = false)
    private Integer lookbackBars;

    @Column(name = "created_at_utc", nullable = false, updatable = false)
    private Instant createdAtUtc;

    @Column(name = "updated_at_utc", nullable = false)
    private Instant updatedAtUtc;

    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();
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

    public StrategyVersionEntity getStrategyVersion() {
        return strategyVersion;
    }

    public void setStrategyVersion(StrategyVersionEntity strategyVersion) {
        this.strategyVersion = strategyVersion;
    }

    public StrategyTimeframe getTimeframe() {
        return timeframe;
    }

    public void setTimeframe(StrategyTimeframe timeframe) {
        this.timeframe = timeframe;
    }

    public TimeframeRole getTfRole() {
        return tfRole;
    }

    public void setTfRole(TimeframeRole tfRole) {
        this.tfRole = tfRole;
    }

    public Integer getLookbackBars() {
        return lookbackBars;
    }

    public void setLookbackBars(Integer lookbackBars) {
        this.lookbackBars = lookbackBars;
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
        StrategyTimeframeEntity that = (StrategyTimeframeEntity) o;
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
        return "StrategyTimeframeEntity{id=" + id + ", timeframe=" + timeframe + ", tfRole=" + tfRole + "}";
    }
}
