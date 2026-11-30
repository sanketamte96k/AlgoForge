package com.algoforge.entity;

import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.enums.ConfigChangeDomain;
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
@Table(name = "configuration_change_logs")
public class ConfigurationChangeLogEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @JdbcTypeCode(SqlTypes.BINARY)
    @Column(name = "external_uuid", nullable = false, unique = true, updatable = false, columnDefinition = "BINARY(16)")
    private UUID externalUuid;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "changed_by_user_id", nullable = false, updatable = false)
    private UserEntity changedByUser;

    @Enumerated(EnumType.STRING)
    @Column(
        name = "config_domain",
        nullable = false,
        updatable = false,
        columnDefinition = "ENUM('RISK','EXCHANGE_SPEC','WORKSPACE_SETTINGS','NOTIFICATIONS')"
    )
    private ConfigChangeDomain configDomain;

    @Column(name = "target_table", nullable = false, updatable = false, length = 64)
    private String targetTable;

    @Column(name = "target_record_id", nullable = false, updatable = false)
    private Long targetRecordId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "previous_json", updatable = false, columnDefinition = "JSON")
    private String previousJson;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "new_json", nullable = false, updatable = false, columnDefinition = "JSON")
    private String newJson;

    @Column(name = "change_reason", nullable = false, updatable = false, length = 255)
    private String changeReason;

    @Column(name = "two_factor_verified", nullable = false, updatable = false)
    private Boolean twoFactorVerified = Boolean.FALSE;

    @Column(name = "changed_at_utc", nullable = false, updatable = false)
    private Instant changedAtUtc;

    @PrePersist
    protected void onCreate() {
        if (this.externalUuid == null) {
            this.externalUuid = UuidV7Generator.generate();
        }
        if (this.twoFactorVerified == null) {
            this.twoFactorVerified = Boolean.FALSE;
        }
        if (this.changedAtUtc == null) {
            this.changedAtUtc = Instant.now();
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

    public UserEntity getChangedByUser() {
        return changedByUser;
    }

    public void setChangedByUser(UserEntity changedByUser) {
        this.changedByUser = changedByUser;
    }

    public ConfigChangeDomain getConfigDomain() {
        return configDomain;
    }

    public void setConfigDomain(ConfigChangeDomain configDomain) {
        this.configDomain = configDomain;
    }

    public String getTargetTable() {
        return targetTable;
    }

    public void setTargetTable(String targetTable) {
        this.targetTable = targetTable;
    }

    public Long getTargetRecordId() {
        return targetRecordId;
    }

    public void setTargetRecordId(Long targetRecordId) {
        this.targetRecordId = targetRecordId;
    }

    public String getPreviousJson() {
        return previousJson;
    }

    public void setPreviousJson(String previousJson) {
        this.previousJson = previousJson;
    }

    public String getNewJson() {
        return newJson;
    }

    public void setNewJson(String newJson) {
        this.newJson = newJson;
    }

    public String getChangeReason() {
        return changeReason;
    }

    public void setChangeReason(String changeReason) {
        this.changeReason = changeReason;
    }

    public Boolean getTwoFactorVerified() {
        return twoFactorVerified;
    }

    public void setTwoFactorVerified(Boolean twoFactorVerified) {
        this.twoFactorVerified = twoFactorVerified;
    }

    public Instant getChangedAtUtc() {
        return changedAtUtc;
    }

    public void setChangedAtUtc(Instant changedAtUtc) {
        this.changedAtUtc = changedAtUtc;
    }

    @Override
    public final boolean equals(Object o) {
        if (this == o) return true;
        if (o == null) return false;
        Class<?> oClass = o instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : o.getClass();
        Class<?> thisClass = this instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : this.getClass();
        if (thisClass != oClass) return false;
        ConfigurationChangeLogEntity that = (ConfigurationChangeLogEntity) o;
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
        return "ConfigurationChangeLogEntity{id=" + id + ", configDomain=" + configDomain + ", targetTable='" + targetTable + "', targetRecordId=" + targetRecordId + "}";
    }
}
