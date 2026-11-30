package com.algoforge.entity;

import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.enums.StrategyLifecycleState;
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
import jakarta.persistence.PostLoad;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.proxy.HibernateProxy;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "strategy_versions")
public class StrategyVersionEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @JdbcTypeCode(SqlTypes.BINARY)
    @Column(name = "external_uuid", nullable = false, unique = true, updatable = false, columnDefinition = "BINARY(16)")
    private UUID externalUuid;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "strategy_id", nullable = false, updatable = false)
    private StrategyEntity strategy;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "parent_version_id", updatable = false)
    private StrategyVersionEntity parentVersion;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "created_by", nullable = false, updatable = false)
    private UserEntity createdBy;

    @Column(name = "version_semver", nullable = false, updatable = false, length = 32)
    private String versionSemver;

    @Column(name = "version_number", nullable = false, updatable = false)
    private Integer versionNumber;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "spec_sha256", nullable = false, length = 64, columnDefinition = "CHAR(64)")
    private String specSha256;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "dsl_spec_json", nullable = false, columnDefinition = "JSON")
    private String dslSpecJson;

    @Enumerated(EnumType.STRING)
    @Column(
        name = "lifecycle_state",
        nullable = false,
        columnDefinition = "ENUM('DEVELOPMENT','BACKTESTING','VALIDATION','PAPER_TRADING','MANUAL_APPROVAL_PENDING','LIVE_APPROVED','LIVE_ACTIVE','PAUSED','RETIRED')"
    )
    private StrategyLifecycleState lifecycleState = StrategyLifecycleState.DEVELOPMENT;

    @Column(name = "is_immutable", nullable = false)
    private Boolean isImmutable = Boolean.FALSE;

    @Column(name = "locked_at_utc")
    private Instant lockedAtUtc;

    @Column(name = "change_summary", length = 255)
    private String changeSummary;

    @Column(name = "created_at_utc", nullable = false, updatable = false)
    private Instant createdAtUtc;

    @Column(name = "updated_at_utc", nullable = false)
    private Instant updatedAtUtc;

    @Transient
    private boolean loadedImmutable;

    @PostLoad
    protected void onLoad() {
        this.loadedImmutable = Boolean.TRUE.equals(this.isImmutable);
    }

    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();
        if (this.externalUuid == null) {
            this.externalUuid = UuidV7Generator.generate();
        }
        if (this.lifecycleState == null) {
            this.lifecycleState = StrategyLifecycleState.DEVELOPMENT;
        }
        if (this.isImmutable == null) {
            this.isImmutable = Boolean.FALSE;
        }
        if (this.lifecycleState != StrategyLifecycleState.DEVELOPMENT && (!Boolean.TRUE.equals(this.isImmutable) || this.lockedAtUtc == null)) {
            throw new IllegalStateException("Non-DEVELOPMENT strategy_versions must have isImmutable=true and lockedAtUtc set.");
        }
        if (this.createdAtUtc == null) {
            this.createdAtUtc = now;
        }
        this.updatedAtUtc = now;
    }

    @PreUpdate
    protected void onUpdate() {
        if (this.loadedImmutable && !Boolean.TRUE.equals(this.isImmutable)) {
            throw new IllegalStateException("Immutable strategy_versions cannot be unlocked; fork a new version instead.");
        }
        if (this.lifecycleState != StrategyLifecycleState.DEVELOPMENT && (!Boolean.TRUE.equals(this.isImmutable) || this.lockedAtUtc == null)) {
            throw new IllegalStateException("Non-DEVELOPMENT strategy_versions must retain isImmutable=true and lockedAtUtc.");
        }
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

    public StrategyEntity getStrategy() {
        return strategy;
    }

    public void setStrategy(StrategyEntity strategy) {
        this.strategy = strategy;
    }

    public StrategyVersionEntity getParentVersion() {
        return parentVersion;
    }

    public void setParentVersion(StrategyVersionEntity parentVersion) {
        this.parentVersion = parentVersion;
    }

    public UserEntity getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(UserEntity createdBy) {
        this.createdBy = createdBy;
    }

    public String getVersionSemver() {
        return versionSemver;
    }

    public void setVersionSemver(String versionSemver) {
        this.versionSemver = versionSemver;
    }

    public Integer getVersionNumber() {
        return versionNumber;
    }

    public void setVersionNumber(Integer versionNumber) {
        this.versionNumber = versionNumber;
    }

    public String getSpecSha256() {
        return specSha256;
    }

    public void setSpecSha256(String specSha256) {
        this.specSha256 = specSha256;
    }

    public String getDslSpecJson() {
        return dslSpecJson;
    }

    public void setDslSpecJson(String dslSpecJson) {
        this.dslSpecJson = dslSpecJson;
    }

    public StrategyLifecycleState getLifecycleState() {
        return lifecycleState;
    }

    public void setLifecycleState(StrategyLifecycleState lifecycleState) {
        this.lifecycleState = lifecycleState;
    }

    public Boolean getIsImmutable() {
        return isImmutable;
    }

    public void setIsImmutable(Boolean isImmutable) {
        this.isImmutable = isImmutable;
    }

    public Instant getLockedAtUtc() {
        return lockedAtUtc;
    }

    public void setLockedAtUtc(Instant lockedAtUtc) {
        this.lockedAtUtc = lockedAtUtc;
    }

    public String getChangeSummary() {
        return changeSummary;
    }

    public void setChangeSummary(String changeSummary) {
        this.changeSummary = changeSummary;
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
        StrategyVersionEntity that = (StrategyVersionEntity) o;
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
        return "StrategyVersionEntity{id=" + id + ", versionSemver='" + versionSemver
            + "', lifecycleState=" + lifecycleState + ", isImmutable=" + isImmutable + "}";
    }
}
