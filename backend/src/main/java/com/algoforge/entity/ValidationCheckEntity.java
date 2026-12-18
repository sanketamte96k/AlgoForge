package com.algoforge.entity;

import com.algoforge.enums.QualificationGateStage;
import com.algoforge.enums.ValidationOutcome;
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
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import java.util.Objects;
import org.hibernate.proxy.HibernateProxy;

@Entity
@Table(
    name = "validation_checks",
    uniqueConstraints = @UniqueConstraint(name = "uq_vc_run_code", columnNames = {"validation_run_id", "check_code"})
)
public class ValidationCheckEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "validation_run_id", nullable = false, updatable = false)
    private ValidationRunEntity validationRun;

    @Column(name = "check_code", nullable = false, length = 48)
    private String checkCode;

    @Column(name = "check_name", nullable = false, length = 120)
    private String checkName;

    @Enumerated(EnumType.STRING)
    @Column(name = "gate_stage", nullable = false, length = 32)
    private QualificationGateStage gateStage = QualificationGateStage.HISTORICAL_BACKTEST;

    @Column(name = "threshold_value", nullable = false, length = 64)
    private String thresholdValue;

    @Column(name = "observed_value", length = 64)
    private String observedValue;

    @Enumerated(EnumType.STRING)
    @Column(name = "check_outcome", nullable = false, columnDefinition = "ENUM('PASS','FAIL','INCOMPLETE')")
    private ValidationOutcome checkOutcome;

    @Column(name = "detail", length = 500)
    private String detail;

    @Column(name = "evidence_source", length = 120)
    private String evidenceSource;

    @Column(name = "evaluated_at_utc")
    private Instant evaluatedAtUtc;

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

    public ValidationRunEntity getValidationRun() {
        return validationRun;
    }

    public void setValidationRun(ValidationRunEntity validationRun) {
        this.validationRun = validationRun;
    }

    public String getCheckCode() {
        return checkCode;
    }

    public void setCheckCode(String checkCode) {
        this.checkCode = checkCode;
    }

    public String getCheckName() {
        return checkName;
    }

    public void setCheckName(String checkName) {
        this.checkName = checkName;
    }

    public String getThresholdValue() {
        return thresholdValue;
    }

    public void setThresholdValue(String thresholdValue) {
        this.thresholdValue = thresholdValue;
    }

    public String getObservedValue() {
        return observedValue;
    }

    public void setObservedValue(String observedValue) {
        this.observedValue = observedValue;
    }

    public ValidationOutcome getCheckOutcome() {
        return checkOutcome;
    }

    public void setCheckOutcome(ValidationOutcome checkOutcome) {
        this.checkOutcome = checkOutcome;
    }

    public String getDetail() {
        return detail;
    }

    public void setDetail(String detail) {
        this.detail = detail;
    }

    public Instant getCreatedAtUtc() {
        return createdAtUtc;
    }

    public Instant getUpdatedAtUtc() {
        return updatedAtUtc;
    }

    public QualificationGateStage getGateStage() {
        return gateStage;
    }

    public void setGateStage(QualificationGateStage gateStage) {
        this.gateStage = gateStage;
    }

    public String getEvidenceSource() {
        return evidenceSource;
    }

    public void setEvidenceSource(String evidenceSource) {
        this.evidenceSource = evidenceSource;
    }

    public Instant getEvaluatedAtUtc() {
        return evaluatedAtUtc;
    }

    public void setEvaluatedAtUtc(Instant evaluatedAtUtc) {
        this.evaluatedAtUtc = evaluatedAtUtc;
    }

    @Override
    public final boolean equals(Object o) {
        if (this == o) return true;
        if (o == null) return false;
        Class<?> oClass = o instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : o.getClass();
        Class<?> thisClass = this instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : this.getClass();
        if (thisClass != oClass) return false;
        ValidationCheckEntity that = (ValidationCheckEntity) o;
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
        return "ValidationCheckEntity{id=" + id + ", checkCode='" + checkCode + "', checkOutcome=" + checkOutcome + "}";
    }
}
