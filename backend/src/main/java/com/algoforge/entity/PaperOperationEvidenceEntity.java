package com.algoforge.entity;

import com.algoforge.common.persistence.UuidV7Generator;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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
@Table(name = "paper_operation_evidence")
public class PaperOperationEvidenceEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @JdbcTypeCode(SqlTypes.BINARY)
    @Column(name = "external_uuid", nullable = false, unique = true, updatable = false, columnDefinition = "BINARY(16)")
    private UUID externalUuid;

    @Column(name = "correlation_id", nullable = false, updatable = false, length = 64)
    private String correlationId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "portfolio_id", updatable = false)
    private PortfolioEntity portfolio;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "paper_trading_session_id", updatable = false)
    private PaperTradingSessionEntity paperTradingSession;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "strategy_version_id", updatable = false)
    private StrategyVersionEntity strategyVersion;

    @Column(name = "evidence_category", nullable = false, updatable = false, length = 48)
    private String evidenceCategory;

    @Column(name = "source_ref", nullable = false, updatable = false, length = 128)
    private String sourceRef;

    @Column(name = "event_time_utc", nullable = false, updatable = false)
    private Instant eventTimeUtc;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "payload_json", nullable = false, updatable = false, columnDefinition = "JSON")
    private String payloadJson;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "payload_sha256", nullable = false, updatable = false, length = 64, columnDefinition = "CHAR(64)")
    private String payloadSha256;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "supersedes_evidence_id", updatable = false)
    private PaperOperationEvidenceEntity supersedesEvidence;

    @Column(name = "created_at_utc", nullable = false, updatable = false)
    private Instant createdAtUtc;

    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();
        if (externalUuid == null) externalUuid = UuidV7Generator.generate();
        if (eventTimeUtc == null) eventTimeUtc = now;
        if (createdAtUtc == null) createdAtUtc = now;
    }

    public Long getId() { return id; }
    public UUID getExternalUuid() { return externalUuid; }
    public void setExternalUuid(UUID externalUuid) { this.externalUuid = externalUuid; }
    public String getCorrelationId() { return correlationId; }
    public void setCorrelationId(String correlationId) { this.correlationId = correlationId; }
    public PortfolioEntity getPortfolio() { return portfolio; }
    public void setPortfolio(PortfolioEntity portfolio) { this.portfolio = portfolio; }
    public PaperTradingSessionEntity getPaperTradingSession() { return paperTradingSession; }
    public void setPaperTradingSession(PaperTradingSessionEntity paperTradingSession) { this.paperTradingSession = paperTradingSession; }
    public StrategyVersionEntity getStrategyVersion() { return strategyVersion; }
    public void setStrategyVersion(StrategyVersionEntity strategyVersion) { this.strategyVersion = strategyVersion; }
    public String getEvidenceCategory() { return evidenceCategory; }
    public void setEvidenceCategory(String evidenceCategory) { this.evidenceCategory = evidenceCategory; }
    public String getSourceRef() { return sourceRef; }
    public void setSourceRef(String sourceRef) { this.sourceRef = sourceRef; }
    public Instant getEventTimeUtc() { return eventTimeUtc; }
    public void setEventTimeUtc(Instant eventTimeUtc) { this.eventTimeUtc = eventTimeUtc; }
    public String getPayloadJson() { return payloadJson; }
    public void setPayloadJson(String payloadJson) { this.payloadJson = payloadJson; }
    public String getPayloadSha256() { return payloadSha256; }
    public void setPayloadSha256(String payloadSha256) { this.payloadSha256 = payloadSha256; }
    public PaperOperationEvidenceEntity getSupersedesEvidence() { return supersedesEvidence; }
    public void setSupersedesEvidence(PaperOperationEvidenceEntity supersedesEvidence) { this.supersedesEvidence = supersedesEvidence; }
    public Instant getCreatedAtUtc() { return createdAtUtc; }

    @Override
    public final boolean equals(Object o) {
        if (this == o) return true;
        if (o == null) return false;
        Class<?> oClass = o instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : o.getClass();
        Class<?> thisClass = this instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : this.getClass();
        if (thisClass != oClass) return false;
        PaperOperationEvidenceEntity that = (PaperOperationEvidenceEntity) o;
        return id != null && Objects.equals(id, that.id);
    }

    @Override
    public final int hashCode() {
        return this instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass().hashCode() : getClass().hashCode();
    }
}
