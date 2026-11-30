package com.algoforge.entity;

import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.enums.AsyncJobStatus;
import com.algoforge.enums.WalkForwardSplitMethod;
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
@Table(name = "walk_forward_runs")
public class WalkForwardRunEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @JdbcTypeCode(SqlTypes.BINARY)
    @Column(name = "external_uuid", nullable = false, unique = true, updatable = false, columnDefinition = "BINARY(16)")
    private UUID externalUuid;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "strategy_version_id", nullable = false)
    private StrategyVersionEntity strategyVersion;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "requested_by", nullable = false)
    private UserEntity requestedBy;

    @Enumerated(EnumType.STRING)
    @Column(name = "split_method", nullable = false, columnDefinition = "ENUM('ROLLING','ANCHORED')")
    private WalkForwardSplitMethod splitMethod;

    @Column(name = "fold_count", nullable = false, columnDefinition = "SMALLINT UNSIGNED")
    private Short foldCount;

    @Column(name = "in_sample_days", nullable = false, columnDefinition = "SMALLINT UNSIGNED")
    private Short inSampleDays;

    @Column(name = "out_of_sample_days", nullable = false, columnDefinition = "SMALLINT UNSIGNED")
    private Short outOfSampleDays;

    @Column(name = "stability_score", precision = 10, scale = 4)
    private BigDecimal stabilityScore;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, columnDefinition = "ENUM('QUEUED','RUNNING','COMPLETED','FAILED')")
    private AsyncJobStatus status;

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

    public StrategyVersionEntity getStrategyVersion() {
        return strategyVersion;
    }

    public void setStrategyVersion(StrategyVersionEntity strategyVersion) {
        this.strategyVersion = strategyVersion;
    }

    public UserEntity getRequestedBy() {
        return requestedBy;
    }

    public void setRequestedBy(UserEntity requestedBy) {
        this.requestedBy = requestedBy;
    }

    public WalkForwardSplitMethod getSplitMethod() {
        return splitMethod;
    }

    public void setSplitMethod(WalkForwardSplitMethod splitMethod) {
        this.splitMethod = splitMethod;
    }

    public Short getFoldCount() {
        return foldCount;
    }

    public void setFoldCount(Short foldCount) {
        this.foldCount = foldCount;
    }

    public Short getInSampleDays() {
        return inSampleDays;
    }

    public void setInSampleDays(Short inSampleDays) {
        this.inSampleDays = inSampleDays;
    }

    public Short getOutOfSampleDays() {
        return outOfSampleDays;
    }

    public void setOutOfSampleDays(Short outOfSampleDays) {
        this.outOfSampleDays = outOfSampleDays;
    }

    public BigDecimal getStabilityScore() {
        return stabilityScore;
    }

    public void setStabilityScore(BigDecimal stabilityScore) {
        this.stabilityScore = stabilityScore;
    }

    public AsyncJobStatus getStatus() {
        return status;
    }

    public void setStatus(AsyncJobStatus status) {
        this.status = status;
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
        WalkForwardRunEntity that = (WalkForwardRunEntity) o;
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
        return "WalkForwardRunEntity{id=" + id + ", splitMethod=" + splitMethod + ", status=" + status + "}";
    }
}
