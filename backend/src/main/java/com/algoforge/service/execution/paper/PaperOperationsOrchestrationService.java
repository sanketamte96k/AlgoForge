package com.algoforge.service.execution.paper;

import com.algoforge.common.api.PagedData;
import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.exception.ResourceNotFoundException;
import com.algoforge.common.mapping.MappingSupport;
import com.algoforge.entity.PaperOrderEntity;
import com.algoforge.entity.PaperTradingSessionEntity;
import com.algoforge.entity.PortfolioEntity;
import com.algoforge.enums.AccountScope;
import com.algoforge.enums.AuditActorType;
import com.algoforge.enums.OperationalAlertSeverity;
import com.algoforge.enums.OrderStatus;
import com.algoforge.enums.OutboxPublishStatus;
import com.algoforge.enums.PaperReportType;
import com.algoforge.enums.PaperSessionStatus;
import com.algoforge.enums.SecurityEventOutcome;
import com.algoforge.enums.SecurityEventSeverity;
import com.algoforge.repository.OutboxEventRepository;
import com.algoforge.repository.PaperOrderRepository;
import com.algoforge.repository.PaperTradingSessionRepository;
import com.algoforge.repository.PortfolioRepository;
import com.algoforge.service.audit.SecurityAuditService;
import com.algoforge.service.execution.paper.dto.PaperOperationsDtos.ExecutionQualityMetricsResponse;
import com.algoforge.service.execution.paper.dto.PaperOperationsDtos.GeneratePaperReportRequest;
import com.algoforge.service.execution.paper.dto.PaperOperationsDtos.MarketDataHealthSummaryResponse;
import com.algoforge.service.execution.paper.dto.PaperOperationsDtos.PaperDailyPnlRecordResponse;
import com.algoforge.service.execution.paper.dto.PaperOperationsDtos.PaperOperationEvidenceResponse;
import com.algoforge.service.execution.paper.dto.PaperOperationsDtos.PaperOperationReportResponse;
import com.algoforge.service.execution.paper.dto.PaperOperationsDtos.PaperOperationalAlertDispatchResponse;
import com.algoforge.service.execution.paper.dto.PaperOperationsDtos.PaperOperationalReconciliationRunResponse;
import com.algoforge.service.execution.paper.dto.PaperOperationsDtos.PaperOperationsOverviewResponse;
import com.algoforge.service.execution.paper.dto.PaperOperationsDtos.PaperPortfolioRiskSummaryResponse;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.PaperTradingMetricsResponse;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.PaperTradingSessionResponse;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Workstream A + F Orchestrator: Safe restart recovery for forward paper sessions, risk halt
 * transitions, reproducible Daily &amp; Session-End evidence report generation, and unified
 * operations overview assembly for the React Forward Paper Operations dashboard.
 */
@Service
public class PaperOperationsOrchestrationService {

    private static final ZoneId IST_ZONE = ZoneId.of("Asia/Kolkata");

    private final PortfolioRepository portfolioRepository;
    private final PaperTradingSessionRepository sessionRepository;
    private final PaperOrderRepository paperOrderRepository;
    private final OutboxEventRepository outboxEventRepository;
    private final PaperMarketDataHealthService marketDataHealthService;
    private final PaperTradingMetricsService metricsService;
    private final PaperExecutionQualityService executionQualityService;
    private final PaperOperationalRiskService riskService;
    private final PaperOperationalReconciliationService reconciliationService;
    private final PaperEvidenceCollectionService evidenceService;
    private final PaperOperationalNotificationService notificationService;
    private final SecurityAuditService securityAuditService;
    private final Clock utcClock;
    private final boolean liveExchangeEnabled;

    public PaperOperationsOrchestrationService(
        PortfolioRepository portfolioRepository,
        PaperTradingSessionRepository sessionRepository,
        PaperOrderRepository paperOrderRepository,
        OutboxEventRepository outboxEventRepository,
        PaperMarketDataHealthService marketDataHealthService,
        PaperTradingMetricsService metricsService,
        PaperExecutionQualityService executionQualityService,
        PaperOperationalRiskService riskService,
        PaperOperationalReconciliationService reconciliationService,
        PaperEvidenceCollectionService evidenceService,
        PaperOperationalNotificationService notificationService,
        SecurityAuditService securityAuditService,
        Clock utcClock,
        @Value("${algoforge.exchange.delta-india.enabled:false}") boolean liveExchangeEnabled
    ) {
        this.portfolioRepository = portfolioRepository;
        this.sessionRepository = sessionRepository;
        this.paperOrderRepository = paperOrderRepository;
        this.outboxEventRepository = outboxEventRepository;
        this.marketDataHealthService = marketDataHealthService;
        this.metricsService = metricsService;
        this.executionQualityService = executionQualityService;
        this.riskService = riskService;
        this.reconciliationService = reconciliationService;
        this.evidenceService = evidenceService;
        this.notificationService = notificationService;
        this.securityAuditService = securityAuditService;
        this.utcClock = utcClock;
        this.liveExchangeEnabled = liveExchangeEnabled;
    }

    /**
     * Restart recovery: scans RUNNING/PAUSED sessions on this portfolio idempotently, verifies open
     * orders against outbox recovery markers without duplicating orders, increments recovery counters,
     * and records SESSION_RECOVERY evidence.
     */
    @Transactional
    @PreAuthorize("hasAuthority('PAPER_TRADE_EXECUTE')")
    public List<PaperTradingSessionResponse> recoverSessionsAfterRestart(
        UUID portfolioUuid,
        Long actorUserId,
        String sourceIp,
        String correlationId
    ) {
        Instant nowUtc = utcClock.instant();
        String corrId = PaperTradingSupport.resolveCorrelationId(correlationId);
        PortfolioEntity portfolio = portfolioRepository.findByExternalUuidForUpdate(portfolioUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Paper portfolio was not found."));
        if (portfolio.getAccountScope() != AccountScope.PAPER) {
            throw new BusinessRuleViolationException("PAPER_SCOPE_REQUIRED", "Only PAPER sessions can undergo forward recovery.");
        }
        PaperTradingSupport.enforcePortfolioOwner(portfolio, actorUserId, "Only the owner may recover paper sessions.");

        List<PaperTradingSessionResponse> recovered = new ArrayList<>();
        int sessPage = 0;
        while (true) {
            Page<PaperTradingSessionEntity> slice = sessionRepository.findByPortfolio_IdOrderByCreatedAtUtcDescIdDesc(
                portfolio.getId(), PageRequest.of(sessPage++, PaperTradingSupport.STREAM_BATCH)
            );
            for (PaperTradingSessionEntity session : slice.getContent()) {
                if (session.getSessionStatus() == PaperSessionStatus.RUNNING
                    || session.getSessionStatus() == PaperSessionStatus.PAUSED) {
                    int openOrdersVerified = 0;
                    int ambiguousOpen = 0;
                    long afterOrderId = 0L;
                    while (true) {
                        var orderSlice = paperOrderRepository.findByPaperTradingSession_IdAndStatusInAndIdGreaterThanOrderByIdAsc(
                            session.getId(),
                            PaperTradingSupport.OPEN_ORDER_STATUSES,
                            afterOrderId,
                            PageRequest.of(0, PaperTradingSupport.STREAM_BATCH)
                        );
                        for (PaperOrderEntity ord : orderSlice.getContent()) {
                            afterOrderId = Math.max(afterOrderId, ord.getId());
                            openOrdersVerified++;
                            if (outboxEventRepository.findByIdempotencyKey("paper-unknown:" + ord.getId())
                                .map(o -> o.getPublishStatus() == OutboxPublishStatus.PENDING)
                                .orElse(false)) {
                                ambiguousOpen++;
                            }
                        }
                        if (!orderSlice.hasNext()) {
                            break;
                        }
                    }
                    session.setRecoveryCount((session.getRecoveryCount() == null ? 0 : session.getRecoveryCount()) + 1);
                    session.setLastRecoveredAtUtc(nowUtc);
                    PaperTradingSessionEntity saved = sessionRepository.saveAndFlush(session);

                    evidenceService.recordEvidence(
                        portfolio, saved, saved.getStrategyVersion(),
                        "SESSION_RESTART_RECOVERY",
                        saved.getExternalUuid().toString(),
                        corrId,
                        Map.of(
                            "recoveryCount", saved.getRecoveryCount(),
                            "openOrdersVerified", openOrdersVerified,
                            "ambiguousOrders", ambiguousOpen,
                            "sessionStatus", saved.getSessionStatus().name()
                        ),
                        null
                    );
                    recovered.add(PaperTradingSupport.toSessionResponse(saved));
                }
            }
            if (!slice.hasNext()) {
                break;
            }
        }

        securityAuditService.recordSecurityAndAudit(
            portfolio.getUser(), AuditActorType.SYSTEM, null,
            "PAPER_SESSIONS_RESTART_RECOVERED", SecurityEventSeverity.INFO, SecurityEventOutcome.SUCCESS,
            "PORTFOLIO", portfolio.getExternalUuid().toString(),
            "Verified and recovered " + recovered.size() + " active/paused paper session(s) cleanly without duplicate orders.",
            null, Map.of("recoveredCount", recovered.size()),
            sourceIp, corrId
        );
        return recovered;
    }

    @Transactional
    @PreAuthorize("hasAnyAuthority('PAPER_TRADE_EXECUTE','AUDIT_READ')")
    public PaperOperationReportResponse generateOperationalReport(
        GeneratePaperReportRequest request,
        Long actorUserId,
        boolean canAuditRead,
        String sourceIp,
        String correlationId
    ) {
        Instant nowUtc = utcClock.instant();
        String corrId = PaperTradingSupport.resolveCorrelationId(correlationId);
        UUID portUuid = MappingSupport.parseUuid(request.portfolioUuid(), "portfolioUuid");
        PortfolioEntity portfolio = portfolioRepository.findByExternalUuid(portUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Paper portfolio was not found."));
        if (portfolio.getAccountScope() != AccountScope.PAPER) {
            throw new BusinessRuleViolationException("PAPER_SCOPE_REQUIRED", "Operational reports require a PAPER portfolio.");
        }
        PaperTradingSupport.enforcePortfolioReadable(
            portfolio, actorUserId, canAuditRead, "You do not have permission to generate paper operational reports."
        );

        PaperTradingSessionEntity session = null;
        if (request.sessionUuid() != null && !request.sessionUuid().isBlank()) {
            UUID sv = MappingSupport.parseUuid(request.sessionUuid(), "sessionUuid");
            session = sessionRepository.findByExternalUuid(sv)
                .orElseThrow(() -> new ResourceNotFoundException("Paper trading session was not found."));
            if (!session.getPortfolio().getId().equals(portfolio.getId())) {
                throw new BusinessRuleViolationException("SESSION_PORTFOLIO_MISMATCH", "Session does not belong to portfolio.");
            }
        }

        LocalDate reportDateIst = request.reportDateIst() != null
            ? request.reportDateIst()
            : LocalDate.ofInstant(nowUtc, IST_ZONE);

        MarketDataHealthSummaryResponse mdHealth = marketDataHealthService.getHealthSummary();
        PaperTradingMetricsResponse metrics = metricsService.computeMetrics(
            portUuid, reportDateIst, portfolio.getReportingCurrency(), actorUserId, canAuditRead
        );
        ExecutionQualityMetricsResponse execQuality = executionQualityService.computeExecutionQuality(
            portUuid, portfolio.getReportingCurrency(), actorUserId, canAuditRead
        );
        PaperPortfolioRiskSummaryResponse riskSummary = riskService.computeRiskSummary(
            portUuid, portfolio.getReportingCurrency(), actorUserId, canAuditRead
        );

        Map<String, Object> summaryPayload = new LinkedHashMap<>();
        summaryPayload.put("reportType", request.reportType().name());
        summaryPayload.put("reportDateIst", reportDateIst.toString());
        summaryPayload.put("liveExecutionDisabled", !liveExchangeEnabled);
        summaryPayload.put("simulationLabel", PaperTradingSupport.SIMULATION_LABEL);
        summaryPayload.put("marketDataHealthy", mdHealth.overallHealthyForEntries());
        summaryPayload.put("metrics", metrics);
        summaryPayload.put("executionQuality", execQuality);
        summaryPayload.put("riskSummary", riskSummary);

        PaperOperationReportResponse report = evidenceService.saveOperationalReport(
            portfolio, session, request.reportType(), reportDateIst, corrId, actorUserId, summaryPayload
        );

        evidenceService.recordEvidence(
            portfolio, session, session != null ? session.getStrategyVersion() : null,
            "REPORT_" + request.reportType().name(),
            report.externalUuid(),
            corrId,
            Map.of("reportUuid", report.externalUuid(), "reportSha256", report.reportSha256(), "dateIst", reportDateIst.toString()),
            null
        );

        notificationService.emitOperationalAlert(
            portfolio.getUser().getId(),
            "PAPER_DAILY_REPORT_READY",
            OperationalAlertSeverity.INFO,
            "PAPER_EVIDENCE_SERVICE",
            "Paper " + request.reportType() + " Evidence Report Generated (" + reportDateIst + ")",
            "Reproducible SHA-256 report generated for portfolio " + portfolio.getExternalUuid() + ".",
            Map.of("reportUuid", report.externalUuid(), "reportSha256", report.reportSha256()),
            "report:" + report.externalUuid(),
            corrId,
            session != null ? session.getStrategyVersion().getExternalUuid() : null,
            session != null ? session.getExternalUuid() : null,
            null
        );

        securityAuditService.recordSecurityAndAudit(
            portfolio.getUser(), AuditActorType.USER, null,
            "PAPER_OPERATIONAL_REPORT_GENERATED", SecurityEventSeverity.INFO, SecurityEventOutcome.SUCCESS,
            "PAPER_OPERATION_REPORT", report.externalUuid(),
            "Generated " + request.reportType() + " evidence report (" + report.reportSha256() + ")",
            null, Map.of("reportType", request.reportType().name(), "dateIst", reportDateIst.toString()),
            sourceIp, corrId
        );
        return report;
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('PAPER_READ')")
    public PaperOperationsOverviewResponse getOperationsOverview(
        UUID portfolioUuid,
        String rawCurrency,
        Long actorUserId,
        boolean canAuditRead
    ) {
        Instant nowUtc = utcClock.instant();
        PortfolioEntity portfolio = portfolioRepository.findByExternalUuid(portfolioUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Paper portfolio was not found."));
        if (portfolio.getAccountScope() != AccountScope.PAPER) {
            throw new BusinessRuleViolationException("PAPER_SCOPE_REQUIRED", "Operations overview requires a PAPER portfolio.");
        }
        PaperTradingSupport.enforcePortfolioReadable(
            portfolio, actorUserId, canAuditRead, "You do not have permission to view forward paper operations."
        );

        String currency = PaperTradingSupport.resolveCurrency(rawCurrency, portfolio);
        LocalDate todayIst = LocalDate.ofInstant(nowUtc, IST_ZONE);

        MarketDataHealthSummaryResponse mdHealth = marketDataHealthService.getHealthSummary();
        PaperTradingMetricsResponse metrics = metricsService.computeMetrics(
            portfolioUuid, todayIst, currency, actorUserId, canAuditRead
        );
        ExecutionQualityMetricsResponse execQuality = executionQualityService.computeExecutionQuality(
            portfolioUuid, currency, actorUserId, canAuditRead
        );
        PaperPortfolioRiskSummaryResponse riskSummary = riskService.computeRiskSummary(
            portfolioUuid, currency, actorUserId, canAuditRead
        );
        PaperOperationalReconciliationRunResponse latestRecon = reconciliationService
            .getLatestReconciliation(portfolioUuid, actorUserId, canAuditRead)
            .orElse(null);

        List<PaperTradingSessionResponse> sessions = sessionRepository
            .findByPortfolio_IdOrderByCreatedAtUtcDescIdDesc(portfolio.getId(), PageRequest.of(0, 20))
            .getContent().stream().map(PaperTradingSupport::toSessionResponse).toList();
        PagedData<PaperDailyPnlRecordResponse> dailyPnlPage = reconciliationService.listDailyPnl(
            portfolioUuid, currency, actorUserId, canAuditRead, PageRequest.of(0, 30)
        );
        PagedData<PaperOperationEvidenceResponse> evidencePage = evidenceService.listPortfolioEvidence(
            portfolioUuid, null, actorUserId, canAuditRead, 0, 25
        );
        PagedData<PaperOperationReportResponse> reportPage = evidenceService.listPortfolioReports(
            portfolioUuid, null, actorUserId, canAuditRead, 0, 15
        );
        PagedData<PaperOperationalAlertDispatchResponse> alertsPage = notificationService.listRecentDispatches(
            portfolio.getUser().getId(), 0, 20
        );

        return new PaperOperationsOverviewResponse(
            portfolioUuid.toString(),
            currency,
            !liveExchangeEnabled,
            mdHealth,
            metrics,
            execQuality,
            riskSummary,
            latestRecon,
            sessions,
            dailyPnlPage.items(),
            evidencePage.items(),
            reportPage.items(),
            alertsPage.items(),
            nowUtc
        );
    }
}
