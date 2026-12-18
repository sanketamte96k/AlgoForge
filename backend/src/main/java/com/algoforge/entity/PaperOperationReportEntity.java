package com.algoforge.entity;

import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.enums.PaperReportType;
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
@Table(name = "paper_operation_reports")
public class PaperOperationReportEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @JdbcTypeCode(SqlTypes.BINARY)
    @Column(name = "external_uuid", nullable = false, unique = true, updatable = false, columnDefinition = "BINARY(16)")
    private UUID externalUuid;

    @Enumerated(EnumType.STRING)
    @Column(name = "report_type", nullable = false, updatable = false, columnDefinition = "ENUM('DAILY','SESSION_END')")
    private PaperReportType reportType;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "portfolio_id", nullable = false, updatable = false)
    private PortfolioEntity portfolio;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "paper_trading_session_id", updatable = false)
    private PaperTradingSessionEntity paperTradingSession;

    @Column(name = "report_date_ist", nullable = false, updatable = false)
    private LocalDate reportDateIst;

    @Column(name = "correlation_id", nullable = false, updatable = false, length = 64)
    private String correlationId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "summary_json", nullable = false, updatable = false, columnDefinition = "JSON")
    private String summaryJson;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "report_sha256", nullable = false, updatable = false, length = 64, columnDefinition = "CHAR(64)")
    private String reportSha256;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "generated_by_user_id", updatable = false)
    private UserEntity generatedByUser;

    @Column(name = "generated_at_utc", nullable = false, updatable = false)
    private Instant generatedAtUtc;

    @PrePersist
    protected void onCreate() {
        if (externalUuid == null) externalUuid = UuidV7Generator.generate();
        if (generatedAtUtc == null) generatedAtUtc = Instant.now();
    }

    public Long getId() { return id; }
    public UUID getExternalUuid() { return externalUuid; }
    public void setExternalUuid(UUID externalUuid) { this.externalUuid = externalUuid; }
    public PaperReportType getReportType() { return reportType; }
    public void setReportType(PaperReportType reportType) { this.reportType = reportType; }
    public PortfolioEntity getPortfolio() { return portfolio; }
    public void setPortfolio(PortfolioEntity portfolio) { this.portfolio = portfolio; }
    public PaperTradingSessionEntity getPaperTradingSession() { return paperTradingSession; }
    public void setPaperTradingSession(PaperTradingSessionEntity paperTradingSession) { this.paperTradingSession = paperTradingSession; }
    public LocalDate getReportDateIst() { return reportDateIst; }
    public void setReportDateIst(LocalDate reportDateIst) { this.reportDateIst = reportDateIst; }
    public String getCorrelationId() { return correlationId; }
    public void setCorrelationId(String correlationId) { this.correlationId = correlationId; }
    public String getSummaryJson() { return summaryJson; }
    public void setSummaryJson(String summaryJson) { this.summaryJson = summaryJson; }
    public String getReportSha256() { return reportSha256; }
    public void setReportSha256(String reportSha256) { this.reportSha256 = reportSha256; }
    public UserEntity getGeneratedByUser() { return generatedByUser; }
    public void setGeneratedByUser(UserEntity generatedByUser) { this.generatedByUser = generatedByUser; }
    public Instant getGeneratedAtUtc() { return generatedAtUtc; }
    public void setGeneratedAtUtc(Instant generatedAtUtc) { this.generatedAtUtc = generatedAtUtc; }

    @Override
    public final boolean equals(Object o) {
        if (this == o) return true;
        if (o == null) return false;
        Class<?> oClass = o instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : o.getClass();
        Class<?> thisClass = this instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : this.getClass();
        if (thisClass != oClass) return false;
        PaperOperationReportEntity that = (PaperOperationReportEntity) o;
        return id != null && Objects.equals(id, that.id);
    }

    @Override
    public final int hashCode() {
        return this instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass().hashCode() : getClass().hashCode();
    }
}
