package com.algoforge.entity;

import com.algoforge.common.persistence.UuidV7Generator;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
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
@Table(name = "two_factor_credentials")
public class TwoFactorCredentialEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @JdbcTypeCode(SqlTypes.BINARY)
    @Column(name = "external_uuid", nullable = false, unique = true, updatable = false, columnDefinition = "BINARY(16)")
    private UUID externalUuid;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, unique = true)
    private UserEntity user;

    @JdbcTypeCode(SqlTypes.VARBINARY)
    @Column(name = "totp_secret_ciphertext", nullable = false, length = 256, columnDefinition = "VARBINARY(256)")
    private byte[] totpSecretCiphertext;

    @JdbcTypeCode(SqlTypes.VARBINARY)
    @Column(name = "wrapped_dek", nullable = false, length = 512, columnDefinition = "VARBINARY(512)")
    private byte[] wrappedDek;

    @JdbcTypeCode(SqlTypes.VARBINARY)
    @Column(name = "iv", nullable = false, length = 16, columnDefinition = "VARBINARY(16)")
    private byte[] iv;

    @JdbcTypeCode(SqlTypes.VARBINARY)
    @Column(name = "auth_tag", nullable = false, length = 32, columnDefinition = "VARBINARY(32)")
    private byte[] authTag;

    @Column(name = "issuer", nullable = false, length = 64)
    private String issuer = "AlgoForge";

    @Column(name = "digits", nullable = false, columnDefinition = "TINYINT UNSIGNED")
    private Byte digits = 6;

    @Column(name = "period_sec", nullable = false, columnDefinition = "TINYINT UNSIGNED")
    private Byte periodSec = 30;

    @Column(name = "is_verified", nullable = false)
    private Boolean isVerified = Boolean.FALSE;

    @Column(name = "last_used_step")
    private Long lastUsedStep;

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
        if (this.issuer == null) {
            this.issuer = "AlgoForge";
        }
        if (this.digits == null) {
            this.digits = 6;
        }
        if (this.periodSec == null) {
            this.periodSec = 30;
        }
        if (this.isVerified == null) {
            this.isVerified = Boolean.FALSE;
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

    public byte[] getTotpSecretCiphertext() {
        return totpSecretCiphertext;
    }

    public void setTotpSecretCiphertext(byte[] totpSecretCiphertext) {
        this.totpSecretCiphertext = totpSecretCiphertext;
    }

    public byte[] getWrappedDek() {
        return wrappedDek;
    }

    public void setWrappedDek(byte[] wrappedDek) {
        this.wrappedDek = wrappedDek;
    }

    public byte[] getIv() {
        return iv;
    }

    public void setIv(byte[] iv) {
        this.iv = iv;
    }

    public byte[] getAuthTag() {
        return authTag;
    }

    public void setAuthTag(byte[] authTag) {
        this.authTag = authTag;
    }

    public String getIssuer() {
        return issuer;
    }

    public void setIssuer(String issuer) {
        this.issuer = issuer;
    }

    public Byte getDigits() {
        return digits;
    }

    public void setDigits(Byte digits) {
        this.digits = digits;
    }

    public Byte getPeriodSec() {
        return periodSec;
    }

    public void setPeriodSec(Byte periodSec) {
        this.periodSec = periodSec;
    }

    public Boolean getIsVerified() {
        return isVerified;
    }

    public void setIsVerified(Boolean isVerified) {
        this.isVerified = isVerified;
    }

    public Long getLastUsedStep() {
        return lastUsedStep;
    }

    public void setLastUsedStep(Long lastUsedStep) {
        this.lastUsedStep = lastUsedStep;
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
        TwoFactorCredentialEntity that = (TwoFactorCredentialEntity) o;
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
        return "TwoFactorCredentialEntity{id=" + id + ", externalUuid=" + externalUuid + ", isVerified=" + isVerified + "}";
    }
}
