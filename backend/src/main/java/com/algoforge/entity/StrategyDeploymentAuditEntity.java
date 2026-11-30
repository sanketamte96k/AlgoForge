package com.algoforge.entity;

import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.enums.DeploymentAuditAction;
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
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.proxy.HibernateProxy;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "strategy_deployment_audit")
public class StrategyDeploymentAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @JdbcTypeCode(SqlTypes.BINARY)
    @Column(name = "external_uuid", nullable = false, unique = true, updatable = false, columnDefinition = "BINARY(16)")
    private UUID externalUuid;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "strategy_version_id", nullable = false, updatable = false)
    private StrategyVersionEntity strategyVersion;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "strategy_deployment_record_id", nullable = false, updatable = false)
    private StrategyDeploymentRecordEntity strategyDeploymentRecord;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "actor_user_id", nullable = false, updatable = false)
    private UserEntity actorUser;

    @Enumerated(EnumType.STRING)
    @Column(
        name = "audit_action",
        nullable = false,
        updatable = false,
        columnDefinition = "ENUM('REQUESTED','MANUAL_APPROVED','DEPLOYED','PAUSED','RESUMED','HALTED','RETIRED','REJECTED')"
    )
    private DeploymentAuditAction auditAction;

    @Column(name = "two_factor_verified", nullable = false, updatable = false)
    private Boolean twoFactorVerified = Boolean.FALSE;

    @Column(name = "comment", nullable = false, updatable = false, length = 500)
    private String comment;

    @Column(name = "occurred_at_utc", nullable = false, updatable = false)
    private Instant occurredAtUtc;

    @PrePersist
    protected void onCreate() {
        if (this.externalUuid == null) {
            this.externalUuid = UuidV7Generator.generate();
        }
        if (this.twoFactorVerified == null) {
            this.twoFactorVerified = Boolean.FALSE;
        }
        if (this.occurredAtUtc == null) {
            this.occurredAtUtc = Instant.now();
        }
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

    public StrategyDeploymentRecordEntity getStrategyDeploymentRecord() {
        return strategyDeploymentRecord;
    }

    public void setStrategyDeploymentRecord(StrategyDeploymentRecordEntity strategyDeploymentRecord) {
        this.strategyDeploymentRecord = strategyDeploymentRecord;
    }

    public UserEntity getActorUser() {
        return actorUser;
    }

    public void setActorUser(UserEntity actorUser) {
        this.actorUser = actorUser;
    }

    public DeploymentAuditAction getAuditAction() {
        return auditAction;
    }

    public void setAuditAction(DeploymentAuditAction auditAction) {
        this.auditAction = auditAction;
    }

    public Boolean getTwoFactorVerified() {
        return twoFactorVerified;
    }

    public void setTwoFactorVerified(Boolean twoFactorVerified) {
        this.twoFactorVerified = twoFactorVerified;
    }

    public String getComment() {
        return comment;
    }

    public void setComment(String comment) {
        this.comment = comment;
    }

    public Instant getOccurredAtUtc() {
        return occurredAtUtc;
    }

    public void setOccurredAtUtc(Instant occurredAtUtc) {
        this.occurredAtUtc = occurredAtUtc;
    }

    @Override
    public final boolean equals(Object o) {
        if (this == o) return true;
        if (o == null) return false;
        Class<?> oClass = o instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : o.getClass();
        Class<?> thisClass = this instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : this.getClass();
        if (thisClass != oClass) return false;
        StrategyDeploymentAuditEntity that = (StrategyDeploymentAuditEntity) o;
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
        return "StrategyDeploymentAuditEntity{id=" + id + ", auditAction=" + auditAction + ", twoFactorVerified=" + twoFactorVerified + "}";
    }
}
