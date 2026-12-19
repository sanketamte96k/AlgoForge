package com.algoforge.entity;

import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.enums.ExternalSourceFormat;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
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
@Table(name = "external_strategy_metadata")
public class ExternalStrategyMetadataEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @JdbcTypeCode(SqlTypes.BINARY)
    @Column(name = "external_uuid", nullable = false, unique = true, updatable = false, columnDefinition = "BINARY(16)")
    private UUID externalUuid;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "strategy_id", nullable = false, unique = true, updatable = false)
    private StrategyEntity strategy;

    @Column(name = "provider_name", nullable = false, length = 120)
    private String providerName;

    @Column(name = "source_url_or_repo", nullable = false, length = 512)
    private String sourceUrlOrRepo;

    @Column(name = "original_strategy_name", nullable = false, length = 160)
    private String originalStrategyName;

    @Column(name = "original_version", nullable = false, length = 64)
    private String originalVersion;

    @Column(name = "source_provenance", nullable = false, length = 500)
    private String sourceProvenance;

    @Enumerated(EnumType.STRING)
    @Column(
        name = "raw_source_format",
        nullable = false,
        columnDefinition = "ENUM('PINE_SCRIPT','PYTHON','PSEUDOCODE','JSON_SPEC','OTHER')"
    )
    private ExternalSourceFormat rawSourceFormat = ExternalSourceFormat.PSEUDOCODE;

    @Column(name = "raw_source_code", columnDefinition = "MEDIUMTEXT")
    private String rawSourceCode;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "raw_source_sha256", length = 64, columnDefinition = "CHAR(64)")
    private String rawSourceSha256;

    @Column(name = "claimed_return_pct", precision = 12, scale = 4)
    private BigDecimal claimedReturnPct;

    @Column(name = "claimed_profit_factor", precision = 10, scale = 4)
    private BigDecimal claimedProfitFactor;

    @Column(name = "claimed_max_drawdown_pct", precision = 10, scale = 4)
    private BigDecimal claimedMaxDrawdownPct;

    @Column(name = "claimed_win_rate_pct", precision = 10, scale = 4)
    private BigDecimal claimedWinRatePct;

    @Column(name = "claimed_timeframe", length = 32)
    private String claimedTimeframe;

    @Column(name = "claimed_notes", length = 1000)
    private String claimedNotes;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "claimed_metadata_json", columnDefinition = "JSON")
    private String claimedMetadataJson;

    @Column(name = "claim_trust_label", nullable = false, length = 24)
    private String claimTrustLabel = "UNVERIFIED";

    @Column(name = "imported_at_utc", nullable = false, updatable = false)
    private Instant importedAtUtc;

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
        this.claimTrustLabel = "UNVERIFIED";
        if (this.importedAtUtc == null) {
            this.importedAtUtc = now;
        }
        if (this.createdAtUtc == null) {
            this.createdAtUtc = now;
        }
        this.updatedAtUtc = now;
    }

    @PreUpdate
    protected void onUpdate() {
        this.claimTrustLabel = "UNVERIFIED";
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

    public String getProviderName() {
        return providerName;
    }

    public void setProviderName(String providerName) {
        this.providerName = providerName;
    }

    public String getSourceUrlOrRepo() {
        return sourceUrlOrRepo;
    }

    public void setSourceUrlOrRepo(String sourceUrlOrRepo) {
        this.sourceUrlOrRepo = sourceUrlOrRepo;
    }

    public String getOriginalStrategyName() {
        return originalStrategyName;
    }

    public void setOriginalStrategyName(String originalStrategyName) {
        this.originalStrategyName = originalStrategyName;
    }

    public String getOriginalVersion() {
        return originalVersion;
    }

    public void setOriginalVersion(String originalVersion) {
        this.originalVersion = originalVersion;
    }

    public String getSourceProvenance() {
        return sourceProvenance;
    }

    public void setSourceProvenance(String sourceProvenance) {
        this.sourceProvenance = sourceProvenance;
    }

    public ExternalSourceFormat getRawSourceFormat() {
        return rawSourceFormat;
    }

    public void setRawSourceFormat(ExternalSourceFormat rawSourceFormat) {
        this.rawSourceFormat = rawSourceFormat;
    }

    public String getRawSourceCode() {
        return rawSourceCode;
    }

    public void setRawSourceCode(String rawSourceCode) {
        this.rawSourceCode = rawSourceCode;
    }

    public String getRawSourceSha256() {
        return rawSourceSha256;
    }

    public void setRawSourceSha256(String rawSourceSha256) {
        this.rawSourceSha256 = rawSourceSha256;
    }

    public BigDecimal getClaimedReturnPct() {
        return claimedReturnPct;
    }

    public void setClaimedReturnPct(BigDecimal claimedReturnPct) {
        this.claimedReturnPct = claimedReturnPct;
    }

    public BigDecimal getClaimedProfitFactor() {
        return claimedProfitFactor;
    }

    public void setClaimedProfitFactor(BigDecimal claimedProfitFactor) {
        this.claimedProfitFactor = claimedProfitFactor;
    }

    public BigDecimal getClaimedMaxDrawdownPct() {
        return claimedMaxDrawdownPct;
    }

    public void setClaimedMaxDrawdownPct(BigDecimal claimedMaxDrawdownPct) {
        this.claimedMaxDrawdownPct = claimedMaxDrawdownPct;
    }

    public BigDecimal getClaimedWinRatePct() {
        return claimedWinRatePct;
    }

    public void setClaimedWinRatePct(BigDecimal claimedWinRatePct) {
        this.claimedWinRatePct = claimedWinRatePct;
    }

    public String getClaimedTimeframe() {
        return claimedTimeframe;
    }

    public void setClaimedTimeframe(String claimedTimeframe) {
        this.claimedTimeframe = claimedTimeframe;
    }

    public String getClaimedNotes() {
        return claimedNotes;
    }

    public void setClaimedNotes(String claimedNotes) {
        this.claimedNotes = claimedNotes;
    }

    public String getClaimedMetadataJson() {
        return claimedMetadataJson;
    }

    public void setClaimedMetadataJson(String claimedMetadataJson) {
        this.claimedMetadataJson = claimedMetadataJson;
    }

    public String getClaimTrustLabel() {
        return claimTrustLabel;
    }

    public Instant getImportedAtUtc() {
        return importedAtUtc;
    }

    public void setImportedAtUtc(Instant importedAtUtc) {
        this.importedAtUtc = importedAtUtc;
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
        ExternalStrategyMetadataEntity that = (ExternalStrategyMetadataEntity) o;
        return id != null && Objects.equals(id, that.id);
    }

    @Override
    public final int hashCode() {
        return this instanceof HibernateProxy p
            ? p.getHibernateLazyInitializer().getPersistentClass().hashCode()
            : getClass().hashCode();
    }
}
