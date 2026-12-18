package com.algoforge.service.execution.paper;

import com.algoforge.common.api.PagedData;
import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.exception.ResourceNotFoundException;
import com.algoforge.common.mapping.MappingSupport;
import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.entity.PaperOperationEvidenceEntity;
import com.algoforge.entity.PaperOperationReportEntity;
import com.algoforge.entity.PaperTradingSessionEntity;
import com.algoforge.entity.PortfolioEntity;
import com.algoforge.entity.StrategyVersionEntity;
import com.algoforge.entity.UserEntity;
import com.algoforge.enums.AccountScope;
import com.algoforge.enums.PaperReportType;
import com.algoforge.repository.PaperOperationEvidenceRepository;
import com.algoforge.repository.PaperOperationReportRepository;
import com.algoforge.repository.PaperTradingSessionRepository;
import com.algoforge.repository.PortfolioRepository;
import com.algoforge.repository.StrategyVersionRepository;
import com.algoforge.repository.UserRepository;
import com.algoforge.service.execution.paper.dto.PaperOperationsDtos.PaperOperationEvidenceResponse;
import com.algoforge.service.execution.paper.dto.PaperOperationsDtos.PaperOperationReportResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/**
 * Workstream F: Append-only SHA-256 checksummed operational evidence capture and reproducible
 * daily / session-end report generator for forward paper-trading operations.
 */
@Service
public class PaperEvidenceCollectionService {

    private final PaperOperationEvidenceRepository evidenceRepository;
    private final PaperOperationReportRepository reportRepository;
    private final PortfolioRepository portfolioRepository;
    private final PaperTradingSessionRepository sessionRepository;
    private final StrategyVersionRepository strategyVersionRepository;
    private final UserRepository userRepository;
    private final ObjectMapper objectMapper;
    private final Clock utcClock;

    public PaperEvidenceCollectionService(
        PaperOperationEvidenceRepository evidenceRepository,
        PaperOperationReportRepository reportRepository,
        PortfolioRepository portfolioRepository,
        PaperTradingSessionRepository sessionRepository,
        StrategyVersionRepository strategyVersionRepository,
        UserRepository userRepository,
        ObjectMapper objectMapper,
        Clock utcClock
    ) {
        this.evidenceRepository = evidenceRepository;
        this.reportRepository = reportRepository;
        this.portfolioRepository = portfolioRepository;
        this.sessionRepository = sessionRepository;
        this.strategyVersionRepository = strategyVersionRepository;
        this.userRepository = userRepository;
        this.objectMapper = objectMapper;
        this.utcClock = utcClock;
    }

    @Transactional
    public PaperOperationEvidenceResponse recordEvidence(
        PortfolioEntity portfolio,
        PaperTradingSessionEntity session,
        StrategyVersionEntity strategyVersion,
        String category,
        String sourceRef,
        String correlationId,
        Map<String, Object> payload,
        UUID supersedesEvidenceUuid
    ) {
        return recordEvidenceInternal(
            portfolio, session, strategyVersion, category, sourceRef, correlationId, payload, supersedesEvidenceUuid
        );
    }

    private PaperOperationEvidenceResponse recordEvidenceInternal(
        PortfolioEntity portfolio,
        PaperTradingSessionEntity session,
        StrategyVersionEntity strategyVersion,
        String category,
        String sourceRef,
        String correlationId,
        Map<String, Object> payload,
        UUID supersedesEvidenceUuid
    ) {
        Instant nowUtc = utcClock.instant();
        String corrId = PaperTradingSupport.resolveCorrelationId(correlationId);
        Map<String, Object> safePayload = payload != null ? payload : Map.of();
        String json = serializeCanonical(safePayload);
        String sha256 = sha256Hex(json);

        PortfolioEntity managedPortfolio = portfolio != null && portfolio.getId() != null
            ? portfolioRepository.findById(portfolio.getId()).orElse(null)
            : portfolio;
        PaperTradingSessionEntity managedSession = session != null && session.getId() != null
            ? sessionRepository.findById(session.getId()).orElse(null)
            : session;
        StrategyVersionEntity managedSv = strategyVersion != null && strategyVersion.getId() != null
            ? strategyVersionRepository.findById(strategyVersion.getId()).orElse(null)
            : strategyVersion;

        PaperOperationEvidenceEntity entity = new PaperOperationEvidenceEntity();
        entity.setExternalUuid(UuidV7Generator.generate());
        entity.setCorrelationId(corrId);
        entity.setPortfolio(managedPortfolio);
        entity.setPaperTradingSession(managedSession);
        entity.setStrategyVersion(managedSv);
        entity.setEvidenceCategory(PaperTradingSupport.truncate(category, 48));
        entity.setSourceRef(PaperTradingSupport.truncate(sourceRef, 128));
        entity.setEventTimeUtc(nowUtc);
        entity.setPayloadJson(json);
        entity.setPayloadSha256(sha256);
        if (supersedesEvidenceUuid != null) {
            PaperOperationEvidenceEntity superseded = evidenceRepository.findByExternalUuid(supersedesEvidenceUuid)
                .orElseThrow(() -> new ResourceNotFoundException("Superseded evidence record was not found."));
            entity.setSupersedesEvidence(superseded);
        }
        PaperOperationEvidenceEntity saved = evidenceRepository.saveAndFlush(entity);
        return toEvidenceResponse(saved);
    }

    @Transactional
    public PaperOperationEvidenceResponse recordCorrectionEvidence(
        UUID supersedesEvidenceUuid,
        String reason,
        String correlationId,
        Map<String, Object> correctedFields
    ) {
        PaperOperationEvidenceEntity prior = evidenceRepository.findByExternalUuid(supersedesEvidenceUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Evidence record to supersede was not found."));
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("supersedesUuid", prior.getExternalUuid().toString());
        envelope.put("correctionReason", reason);
        envelope.put("correctedFields", correctedFields != null ? correctedFields : Map.of());
        return recordEvidenceInternal(
            prior.getPortfolio(),
            prior.getPaperTradingSession(),
            prior.getStrategyVersion(),
            prior.getEvidenceCategory() + "_CORRECTION",
            prior.getSourceRef(),
            correlationId,
            envelope,
            prior.getExternalUuid()
        );
    }

    @Transactional
    public PaperOperationReportResponse saveOperationalReport(
        PortfolioEntity portfolio,
        PaperTradingSessionEntity session,
        PaperReportType reportType,
        LocalDate reportDateIst,
        String correlationId,
        Long generatedByUserId,
        Map<String, Object> summaryPayload
    ) {
        Instant nowUtc = utcClock.instant();
        String corrId = PaperTradingSupport.resolveCorrelationId(correlationId);
        String json = serializeCanonical(summaryPayload != null ? summaryPayload : Map.of());
        String sha256 = sha256Hex(json);

        UserEntity actor = generatedByUserId != null
            ? userRepository.findById(generatedByUserId).orElse(null)
            : null;

        PaperOperationReportEntity report = new PaperOperationReportEntity();
        report.setExternalUuid(UuidV7Generator.generate());
        report.setReportType(reportType);
        report.setPortfolio(portfolio);
        report.setPaperTradingSession(session);
        report.setReportDateIst(reportDateIst);
        report.setCorrelationId(corrId);
        report.setSummaryJson(json);
        report.setReportSha256(sha256);
        report.setGeneratedByUser(actor);
        report.setGeneratedAtUtc(nowUtc);
        return toReportResponse(reportRepository.saveAndFlush(report));
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAnyAuthority('PAPER_READ','AUDIT_READ')")
    public PagedData<PaperOperationEvidenceResponse> listPortfolioEvidence(
        UUID portfolioUuid,
        String category,
        Long actorUserId,
        boolean canAuditRead,
        int page,
        int size
    ) {
        PortfolioEntity portfolio = portfolioRepository.findByExternalUuid(portfolioUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Paper portfolio was not found."));
        if (portfolio.getAccountScope() != AccountScope.PAPER) {
            throw new BusinessRuleViolationException(
                "PAPER_SCOPE_REQUIRED",
                "Only PAPER portfolios have paper operational evidence."
            );
        }
        PaperTradingSupport.enforcePortfolioReadable(
            portfolio, actorUserId, canAuditRead, "You do not have permission to view paper operation evidence."
        );
        PageRequest pr = PageRequest.of(page, Math.min(Math.max(1, size), 100));
        Page<PaperOperationEvidenceEntity> res = (category != null && !category.isBlank())
            ? evidenceRepository.findByPortfolio_IdAndEvidenceCategoryOrderByEventTimeUtcDescIdDesc(
                portfolio.getId(), category.trim().toUpperCase(java.util.Locale.ROOT), pr)
            : evidenceRepository.findByPortfolio_IdOrderByEventTimeUtcDescIdDesc(portfolio.getId(), pr);
        return PagedData.fromPage(res, PaperEvidenceCollectionService::toEvidenceResponse);
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAnyAuthority('PAPER_READ','AUDIT_READ')")
    public PagedData<PaperOperationReportResponse> listPortfolioReports(
        UUID portfolioUuid,
        PaperReportType reportType,
        Long actorUserId,
        boolean canAuditRead,
        int page,
        int size
    ) {
        PortfolioEntity portfolio = portfolioRepository.findByExternalUuid(portfolioUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Paper portfolio was not found."));
        if (portfolio.getAccountScope() != AccountScope.PAPER) {
            throw new BusinessRuleViolationException(
                "PAPER_SCOPE_REQUIRED",
                "Only PAPER portfolios have paper operational reports."
            );
        }
        PaperTradingSupport.enforcePortfolioReadable(
            portfolio, actorUserId, canAuditRead, "You do not have permission to view paper operational reports."
        );
        PageRequest pr = PageRequest.of(page, Math.min(Math.max(1, size), 100));
        Page<PaperOperationReportEntity> res = reportType != null
            ? reportRepository.findByPortfolio_IdAndReportTypeOrderByGeneratedAtUtcDescIdDesc(portfolio.getId(), reportType, pr)
            : reportRepository.findByPortfolio_IdOrderByGeneratedAtUtcDescIdDesc(portfolio.getId(), pr);
        return PagedData.fromPage(res, PaperEvidenceCollectionService::toReportResponse);
    }

    private String serializeCanonical(Map<String, Object> payload) {
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (Exception ex) {
            return "{\"serializationFallback\":true}";
        }
    }

    public static String sha256Hex(String input) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    public static PaperOperationEvidenceResponse toEvidenceResponse(PaperOperationEvidenceEntity e) {
        if (e.getPortfolio() != null) {
            org.hibernate.Hibernate.initialize(e.getPortfolio());
        }
        if (e.getPaperTradingSession() != null) {
            org.hibernate.Hibernate.initialize(e.getPaperTradingSession());
        }
        if (e.getStrategyVersion() != null) {
            org.hibernate.Hibernate.initialize(e.getStrategyVersion());
        }
        if (e.getSupersedesEvidence() != null) {
            org.hibernate.Hibernate.initialize(e.getSupersedesEvidence());
        }
        return new PaperOperationEvidenceResponse(
            MappingSupport.toUuidString(e.getExternalUuid()),
            e.getCorrelationId(),
            e.getPortfolio() == null ? null : MappingSupport.toUuidString(e.getPortfolio().getExternalUuid()),
            e.getPaperTradingSession() == null ? null : MappingSupport.toUuidString(e.getPaperTradingSession().getExternalUuid()),
            e.getStrategyVersion() == null ? null : MappingSupport.toUuidString(e.getStrategyVersion().getExternalUuid()),
            e.getEvidenceCategory(),
            e.getSourceRef(),
            MappingSupport.preserveUtc(e.getEventTimeUtc()),
            e.getPayloadJson(),
            e.getPayloadSha256(),
            e.getSupersedesEvidence() == null ? null : MappingSupport.toUuidString(e.getSupersedesEvidence().getExternalUuid()),
            MappingSupport.preserveUtc(e.getCreatedAtUtc())
        );
    }

    public static PaperOperationReportResponse toReportResponse(PaperOperationReportEntity r) {
        return new PaperOperationReportResponse(
            MappingSupport.toUuidString(r.getExternalUuid()),
            r.getReportType(),
            MappingSupport.toUuidString(r.getPortfolio().getExternalUuid()),
            r.getPaperTradingSession() == null ? null : MappingSupport.toUuidString(r.getPaperTradingSession().getExternalUuid()),
            r.getReportDateIst(),
            r.getCorrelationId(),
            r.getSummaryJson(),
            r.getReportSha256(),
            MappingSupport.preserveUtc(r.getGeneratedAtUtc())
        );
    }
}
