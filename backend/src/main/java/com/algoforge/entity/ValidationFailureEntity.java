package com.algoforge.entity;

import com.algoforge.enums.ValidationSeverity;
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
import org.hibernate.proxy.HibernateProxy;

@Entity
@Table(name = "validation_failures")
public class ValidationFailureEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "validation_run_id", nullable = false, updatable = false)
    private ValidationRunEntity validationRun;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "validation_check_id", updatable = false)
    private ValidationCheckEntity validationCheck;

    @Column(name = "failure_code", nullable = false, updatable = false, length = 48)
    private String failureCode;

    @Enumerated(EnumType.STRING)
    @Column(name = "severity", nullable = false, updatable = false, columnDefinition = "ENUM('BLOCKER','WARNING')")
    private ValidationSeverity severity;

    @Column(name = "reason_detail", nullable = false, updatable = false, length = 500)
    private String reasonDetail;

    @Column(name = "created_at_utc", nullable = false, updatable = false)
    private Instant createdAtUtc;

    @PrePersist
    protected void onCreate() {
        if (this.createdAtUtc == null) {
            this.createdAtUtc = Instant.now();
        }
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

    public ValidationCheckEntity getValidationCheck() {
        return validationCheck;
    }

    public void setValidationCheck(ValidationCheckEntity validationCheck) {
        this.validationCheck = validationCheck;
    }

    public String getFailureCode() {
        return failureCode;
    }

    public void setFailureCode(String failureCode) {
        this.failureCode = failureCode;
    }

    public ValidationSeverity getSeverity() {
        return severity;
    }

    public void setSeverity(ValidationSeverity severity) {
        this.severity = severity;
    }

    public String getReasonDetail() {
        return reasonDetail;
    }

    public void setReasonDetail(String reasonDetail) {
        this.reasonDetail = reasonDetail;
    }

    public Instant getCreatedAtUtc() {
        return createdAtUtc;
    }

    @Override
    public final boolean equals(Object o) {
        if (this == o) return true;
        if (o == null) return false;
        Class<?> oClass = o instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : o.getClass();
        Class<?> thisClass = this instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : this.getClass();
        if (thisClass != oClass) return false;
        ValidationFailureEntity that = (ValidationFailureEntity) o;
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
        return "ValidationFailureEntity{id=" + id + ", failureCode='" + failureCode + "', severity=" + severity + "}";
    }
}
