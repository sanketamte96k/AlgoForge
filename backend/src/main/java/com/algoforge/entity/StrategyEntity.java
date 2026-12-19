package com.algoforge.entity;

import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.enums.StrategyCategory;
import com.algoforge.enums.StrategyOrigin;
import com.algoforge.enums.StrategyVerificationStatus;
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
@Table(name = "strategies")
public class StrategyEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @JdbcTypeCode(SqlTypes.BINARY)
    @Column(name = "external_uuid", nullable = false, unique = true, updatable = false, columnDefinition = "BINARY(16)")
    private UUID externalUuid;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "owner_user_id", nullable = false)
    private UserEntity ownerUser;

    @Column(name = "slug", nullable = false, length = 80)
    private String slug;

    @Column(name = "name", nullable = false, length = 120)
    private String name;

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(
        name = "strategy_origin",
        nullable = false,
        columnDefinition = "ENUM('NATIVE','EXTERNAL_IMPORT')"
    )
    private StrategyOrigin strategyOrigin = StrategyOrigin.NATIVE;

    @Enumerated(EnumType.STRING)
    @Column(
        name = "strategy_category",
        nullable = false,
        columnDefinition = "ENUM('TREND_FOLLOWING','TREND_PULLBACK','BREAKOUT','MEAN_REVERSION','MOMENTUM','CUSTOM')"
    )
    private StrategyCategory strategyCategory = StrategyCategory.CUSTOM;

    @Enumerated(EnumType.STRING)
    @Column(
        name = "verification_status",
        nullable = false,
        columnDefinition = "ENUM('UNVERIFIED','PENDING_VERIFICATION','VERIFIED_REPRODUCED','REJECTED')"
    )
    private StrategyVerificationStatus verificationStatus = StrategyVerificationStatus.UNVERIFIED;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "current_version_id")
    private StrategyVersionEntity currentVersion;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "proposed_instruments_json", columnDefinition = "JSON")
    private String proposedInstrumentsJson;

    @Column(name = "archived_at_utc")
    private Instant archivedAtUtc;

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

    public UserEntity getOwnerUser() {
        return ownerUser;
    }

    public void setOwnerUser(UserEntity ownerUser) {
        this.ownerUser = ownerUser;
    }

    public String getSlug() {
        return slug;
    }

    public void setSlug(String slug) {
        this.slug = slug;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public StrategyOrigin getStrategyOrigin() {
        return strategyOrigin;
    }

    public void setStrategyOrigin(StrategyOrigin strategyOrigin) {
        this.strategyOrigin = strategyOrigin;
    }

    public StrategyCategory getStrategyCategory() {
        return strategyCategory;
    }

    public void setStrategyCategory(StrategyCategory strategyCategory) {
        this.strategyCategory = strategyCategory;
    }

    public StrategyVerificationStatus getVerificationStatus() {
        return verificationStatus;
    }

    public void setVerificationStatus(StrategyVerificationStatus verificationStatus) {
        this.verificationStatus = verificationStatus;
    }

    public StrategyVersionEntity getCurrentVersion() {
        return currentVersion;
    }

    public void setCurrentVersion(StrategyVersionEntity currentVersion) {
        this.currentVersion = currentVersion;
    }

    public String getProposedInstrumentsJson() {
        return proposedInstrumentsJson;
    }

    public void setProposedInstrumentsJson(String proposedInstrumentsJson) {
        this.proposedInstrumentsJson = proposedInstrumentsJson;
    }

    public Instant getArchivedAtUtc() {
        return archivedAtUtc;
    }

    public void setArchivedAtUtc(Instant archivedAtUtc) {
        this.archivedAtUtc = archivedAtUtc;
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
        StrategyEntity that = (StrategyEntity) o;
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
        return "StrategyEntity{id=" + id + ", slug='" + slug + "', name='" + name + "'}";
    }
}
