package com.algoforge.entity;

import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.enums.KmsAdapterType;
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
@Table(name = "encrypted_api_credentials")
public class EncryptedApiCredentialEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @JdbcTypeCode(SqlTypes.BINARY)
    @Column(name = "external_uuid", nullable = false, unique = true, updatable = false, columnDefinition = "BINARY(16)")
    private UUID externalUuid;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "exchange_account_id", nullable = false)
    private ExchangeAccountEntity exchangeAccount;

    @Column(name = "key_alias", nullable = false, length = 64)
    private String keyAlias;

    @Column(name = "vault_secret_path", nullable = false, length = 255)
    private String vaultSecretPath;

    @Enumerated(EnumType.STRING)
    @Column(name = "kms_adapter_type", nullable = false, columnDefinition = "ENUM('HASHICORP_VAULT','CLOUD_KMS','LOCAL_HSM_SIM')")
    private KmsAdapterType kmsAdapterType;

    @Column(name = "kek_version", nullable = false, length = 64)
    private String kekVersion;

    @JdbcTypeCode(SqlTypes.VARBINARY)
    @Column(name = "wrapped_dek", nullable = false, length = 512, columnDefinition = "VARBINARY(512)")
    private byte[] wrappedDek;

    @JdbcTypeCode(SqlTypes.VARBINARY)
    @Column(name = "iv", nullable = false, length = 16, columnDefinition = "VARBINARY(16)")
    private byte[] iv;

    @JdbcTypeCode(SqlTypes.VARBINARY)
    @Column(name = "auth_tag", nullable = false, length = 32, columnDefinition = "VARBINARY(32)")
    private byte[] authTag;

    @JdbcTypeCode(SqlTypes.VARBINARY)
    @Column(name = "encrypted_payload", nullable = false, length = 2048, columnDefinition = "VARBINARY(2048)")
    private byte[] encryptedPayload;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "api_key_last4", nullable = false, length = 4, columnDefinition = "CHAR(4)")
    private String apiKeyLast4;

    @Column(name = "permissions_scope", nullable = false, length = 128)
    private String permissionsScope;

    @Column(name = "is_active", nullable = false)
    private Boolean isActive = Boolean.TRUE;

    @Column(name = "rotated_at_utc")
    private Instant rotatedAtUtc;

    @Column(name = "revoked_at_utc")
    private Instant revokedAtUtc;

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

    public ExchangeAccountEntity getExchangeAccount() {
        return exchangeAccount;
    }

    public void setExchangeAccount(ExchangeAccountEntity exchangeAccount) {
        this.exchangeAccount = exchangeAccount;
    }

    public String getKeyAlias() {
        return keyAlias;
    }

    public void setKeyAlias(String keyAlias) {
        this.keyAlias = keyAlias;
    }

    public String getVaultSecretPath() {
        return vaultSecretPath;
    }

    public void setVaultSecretPath(String vaultSecretPath) {
        this.vaultSecretPath = vaultSecretPath;
    }

    public KmsAdapterType getKmsAdapterType() {
        return kmsAdapterType;
    }

    public void setKmsAdapterType(KmsAdapterType kmsAdapterType) {
        this.kmsAdapterType = kmsAdapterType;
    }

    public String getKekVersion() {
        return kekVersion;
    }

    public void setKekVersion(String kekVersion) {
        this.kekVersion = kekVersion;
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

    public byte[] getEncryptedPayload() {
        return encryptedPayload;
    }

    public void setEncryptedPayload(byte[] encryptedPayload) {
        this.encryptedPayload = encryptedPayload;
    }

    public String getApiKeyLast4() {
        return apiKeyLast4;
    }

    public void setApiKeyLast4(String apiKeyLast4) {
        this.apiKeyLast4 = apiKeyLast4;
    }

    public String getPermissionsScope() {
        return permissionsScope;
    }

    public void setPermissionsScope(String permissionsScope) {
        this.permissionsScope = permissionsScope;
    }

    public Boolean getIsActive() {
        return isActive;
    }

    public void setIsActive(Boolean isActive) {
        this.isActive = isActive;
    }

    public Instant getRotatedAtUtc() {
        return rotatedAtUtc;
    }

    public void setRotatedAtUtc(Instant rotatedAtUtc) {
        this.rotatedAtUtc = rotatedAtUtc;
    }

    public Instant getRevokedAtUtc() {
        return revokedAtUtc;
    }

    public void setRevokedAtUtc(Instant revokedAtUtc) {
        this.revokedAtUtc = revokedAtUtc;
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
        EncryptedApiCredentialEntity that = (EncryptedApiCredentialEntity) o;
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
        return "EncryptedApiCredentialEntity{id=" + id + ", keyAlias='" + keyAlias
            + "', apiKeyLast4='" + apiKeyLast4 + "', isActive=" + isActive + "}";
    }
}
