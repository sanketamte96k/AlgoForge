package com.algoforge.entity;

import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.enums.QualificationStatus;
import com.algoforge.enums.ValidationOutcome;
import com.algoforge.enums.ValidationStage;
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
@Table(name = "validation_runs")
public class ValidationRunEntity {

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

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "backtest_run_id")
    private BacktestRunEntity backtestRun;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "oos_backtest_run_id")
    private BacktestRunEntity oosBacktestRun;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "walk_forward_run_id")
    private WalkForwardRunEntity walkForwardRun;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "paper_portfolio_id")
    private PortfolioEntity paperPortfolio;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "initiated_by")
    private UserEntity initiatedBy;

    @Enumerated(EnumType.STRING)
    @Column(name = "validation_stage", nullable = false, updatable = false, columnDefinition = "ENUM('QUANT_GATE','PAPER_QUALIFICATION','PRE_LIVE_REVIEW')")
    private ValidationStage validationStage;

    @Enumerated(EnumType.STRING)
    @Column(name = "overall_outcome", nullable = false, columnDefinition = "ENUM('PASS','FAIL','INCOMPLETE')")
    private ValidationOutcome overallOutcome = ValidationOutcome.INCOMPLETE;

    @Enumerated(EnumType.STRING)
    @Column(name = "qualification_status", nullable = false, length = 40)
    private QualificationStatus qualificationStatus = QualificationStatus.NOT_SUBMITTED;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "strategy_spec_hash", length = 64, columnDefinition = "CHAR(64)")
    private String strategySpecHash;

    @Column(name = "engine_version", nullable = false, length = 32)
    private String engineVersion = "16.4.3.7-v1";

    @Column(name = "correlation_id", length = 64)
    private String correlationId;

    @Column(name = "idempotency_key", length = 128)
    private String idempotencyKey;

    @Column(name = "evidence_start_utc")
    private Instant evidenceStartUtc;

    @Column(name = "evidence_end_utc")
    private Instant evidenceEndUtc;

    @Column(name = "expires_at_utc")
    private Instant expiresAtUtc;

    @Column(name = "suspended_at_utc")
    private Instant suspendedAtUtc;

    @Column(name = "suspension_reason", length = 500)
    private String suspensionReason;

    @Column(name = "summary_detail", length = 500)
    private String summaryDetail;

    @Column(name = "completed_at_utc")
    private Instant completedAtUtc;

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
        if (this.overallOutcome == null) {
            this.overallOutcome = ValidationOutcome.INCOMPLETE;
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

    public BacktestRunEntity getBacktestRun() {
        return backtestRun;
    }

    public void setBacktestRun(BacktestRunEntity backtestRun) {
        this.backtestRun = backtestRun;
    }

    public UserEntity getInitiatedBy() {
        return initiatedBy;
    }

    public void setInitiatedBy(UserEntity initiatedBy) {
        this.initiatedBy = initiatedBy;
    }

    public ValidationStage getValidationStage() {
        return validationStage;
    }

    public void setValidationStage(ValidationStage validationStage) {
        this.validationStage = validationStage;
    }

    public ValidationOutcome getOverallOutcome() {
        return overallOutcome;
    }

    public void setOverallOutcome(ValidationOutcome overallOutcome) {
        this.overallOutcome = overallOutcome;
    }

    public Instant getCompletedAtUtc() {
        return completedAtUtc;
    }

    public void setCompletedAtUtc(Instant completedAtUtc) {
        this.completedAtUtc = completedAtUtc;
    }

    public Instant getCreatedAtUtc() {
        return createdAtUtc;
    }

    public Instant getUpdatedAtUtc() {
        return updatedAtUtc;
    }

    public BacktestRunEntity getOosBacktestRun() {
        return oosBacktestRun;
    }

    public void setOosBacktestRun(BacktestRunEntity oosBacktestRun) {
        this.oosBacktestRun = oosBacktestRun;
    }

    public WalkForwardRunEntity getWalkForwardRun() {
        return walkForwardRun;
    }

    public void setWalkForwardRun(WalkForwardRunEntity walkForwardRun) {
        this.walkForwardRun = walkForwardRun;
    }

    public PortfolioEntity getPaperPortfolio() {
        return paperPortfolio;
    }

    public void setPaperPortfolio(PortfolioEntity paperPortfolio) {
        this.paperPortfolio = paperPortfolio;
    }

    public QualificationStatus getQualificationStatus() {
        return qualificationStatus;
    }

    public void setQualificationStatus(QualificationStatus qualificationStatus) {
        this.qualificationStatus = qualificationStatus;
    }

    public String getStrategySpecHash() {
        return strategySpecHash;
    }

    public void setStrategySpecHash(String strategySpecHash) {
        this.strategySpecHash = strategySpecHash;
    }

    public String getEngineVersion() {
        return engineVersion;
    }

    public void setEngineVersion(String engineVersion) {
        this.engineVersion = engineVersion;
    }

    public String getCorrelationId() {
        return correlationId;
    }

    public void setCorrelationId(String correlationId) {
        this.correlationId = correlationId;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public void setIdempotencyKey(String idempotencyKey) {
        this.idempotencyKey = idempotencyKey;
    }

    public Instant getEvidenceStartUtc() {
        return evidenceStartUtc;
    }

    public void setEvidenceStartUtc(Instant evidenceStartUtc) {
        this.evidenceStartUtc = evidenceStartUtc;
    }

    public Instant getEvidenceEndUtc() {
        return evidenceEndUtc;
    }

    public void setEvidenceEndUtc(Instant evidenceEndUtc) {
        this.evidenceEndUtc = evidenceEndUtc;
    }

    public Instant getExpiresAtUtc() {
        return expiresAtUtc;
    }

    public void setExpiresAtUtc(Instant expiresAtUtc) {
        this.expiresAtUtc = expiresAtUtc;
    }

    public Instant getSuspendedAtUtc() {
        return suspendedAtUtc;
    }

    public void setSuspendedAtUtc(Instant suspendedAtUtc) {
        this.suspendedAtUtc = suspendedAtUtc;
    }

    public String getSuspensionReason() {
        return suspensionReason;
    }

    public void setSuspensionReason(String suspensionReason) {
        this.suspensionReason = suspensionReason;
    }

    public String getSummaryDetail() {
        return summaryDetail;
    }

    public void setSummaryDetail(String summaryDetail) {
        this.summaryDetail = summaryDetail;
    }

    @Override
    public final boolean equals(Object o) {
        if (this == o) return true;
        if (o == null) return false;
        Class<?> oClass = o instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : o.getClass();
        Class<?> thisClass = this instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : this.getClass();
        if (thisClass != oClass) return false;
        ValidationRunEntity that = (ValidationRunEntity) o;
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
        return "ValidationRunEntity{id=" + id + ", validationStage=" + validationStage + ", overallOutcome=" + overallOutcome + "}";
    }
}
