package com.algoforge.entity;

import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.enums.PaperReconciliationStatus;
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
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.proxy.HibernateProxy;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "paper_reconciliation_runs")
public class PaperReconciliationRunEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @JdbcTypeCode(SqlTypes.BINARY)
    @Column(name = "external_uuid", nullable = false, unique = true, updatable = false, columnDefinition = "BINARY(16)")
    private UUID externalUuid;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "portfolio_id", nullable = false, updatable = false)
    private PortfolioEntity portfolio;

    @Column(name = "reconciliation_date_ist", nullable = false, updatable = false)
    private LocalDate reconciliationDateIst;

    @Column(name = "currency", nullable = false, updatable = false, length = 16)
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, columnDefinition = "ENUM('BALANCED','WARNING','DISCREPANCY_BLOCKED')")
    private PaperReconciliationStatus status;

    @Column(name = "orders_checked", nullable = false)
    private Integer ordersChecked = 0;

    @Column(name = "fills_checked", nullable = false)
    private Integer fillsChecked = 0;

    @Column(name = "positions_checked", nullable = false)
    private Integer positionsChecked = 0;

    @Column(name = "snapshots_checked", nullable = false)
    private Integer snapshotsChecked = 0;

    @Column(name = "ambiguous_orders_count", nullable = false)
    private Integer ambiguousOrdersCount = 0;

    @Column(name = "discrepancy_count", nullable = false)
    private Integer discrepancyCount = 0;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "discrepancies_json", columnDefinition = "JSON")
    private String discrepanciesJson;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "resolved_by_run_id")
    private PaperReconciliationRunEntity resolvedByRun;

    @Column(name = "correlation_id", nullable = false, length = 64)
    private String correlationId;

    @Column(name = "reconciled_at_utc", nullable = false, updatable = false)
    private Instant reconciledAtUtc;

    @PrePersist
    protected void onCreate() {
        if (externalUuid == null) externalUuid = UuidV7Generator.generate();
        if (reconciledAtUtc == null) reconciledAtUtc = Instant.now();
    }

    public Long getId() { return id; }
    public UUID getExternalUuid() { return externalUuid; }
    public void setExternalUuid(UUID externalUuid) { this.externalUuid = externalUuid; }
    public PortfolioEntity getPortfolio() { return portfolio; }
    public void setPortfolio(PortfolioEntity portfolio) { this.portfolio = portfolio; }
    public LocalDate getReconciliationDateIst() { return reconciliationDateIst; }
    public void setReconciliationDateIst(LocalDate reconciliationDateIst) { this.reconciliationDateIst = reconciliationDateIst; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public PaperReconciliationStatus getStatus() { return status; }
    public void setStatus(PaperReconciliationStatus status) { this.status = status; }
    public Integer getOrdersChecked() { return ordersChecked; }
    public void setOrdersChecked(Integer ordersChecked) { this.ordersChecked = ordersChecked; }
    public Integer getFillsChecked() { return fillsChecked; }
    public void setFillsChecked(Integer fillsChecked) { this.fillsChecked = fillsChecked; }
    public Integer getPositionsChecked() { return positionsChecked; }
    public void setPositionsChecked(Integer positionsChecked) { this.positionsChecked = positionsChecked; }
    public Integer getSnapshotsChecked() { return snapshotsChecked; }
    public void setSnapshotsChecked(Integer snapshotsChecked) { this.snapshotsChecked = snapshotsChecked; }
    public Integer getAmbiguousOrdersCount() { return ambiguousOrdersCount; }
    public void setAmbiguousOrdersCount(Integer ambiguousOrdersCount) { this.ambiguousOrdersCount = ambiguousOrdersCount; }
    public Integer getDiscrepancyCount() { return discrepancyCount; }
    public void setDiscrepancyCount(Integer discrepancyCount) { this.discrepancyCount = discrepancyCount; }
    public String getDiscrepanciesJson() { return discrepanciesJson; }
    public void setDiscrepanciesJson(String discrepanciesJson) { this.discrepanciesJson = discrepanciesJson; }
    public PaperReconciliationRunEntity getResolvedByRun() { return resolvedByRun; }
    public void setResolvedByRun(PaperReconciliationRunEntity resolvedByRun) { this.resolvedByRun = resolvedByRun; }
    public String getCorrelationId() { return correlationId; }
    public void setCorrelationId(String correlationId) { this.correlationId = correlationId; }
    public Instant getReconciledAtUtc() { return reconciledAtUtc; }
    public void setReconciledAtUtc(Instant reconciledAtUtc) { this.reconciledAtUtc = reconciledAtUtc; }

    @Override
    public final boolean equals(Object o) {
        if (this == o) return true;
        if (o == null) return false;
        Class<?> oClass = o instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : o.getClass();
        Class<?> thisClass = this instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : this.getClass();
        if (thisClass != oClass) return false;
        PaperReconciliationRunEntity that = (PaperReconciliationRunEntity) o;
        return id != null && Objects.equals(id, that.id);
    }

    @Override
    public final int hashCode() {
        return this instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass().hashCode() : getClass().hashCode();
    }
}
