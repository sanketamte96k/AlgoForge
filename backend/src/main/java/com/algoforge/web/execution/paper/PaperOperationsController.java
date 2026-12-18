package com.algoforge.web.execution.paper;

import com.algoforge.common.api.ApiResponse;
import com.algoforge.common.api.PagedData;
import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.exception.ResourceNotFoundException;
import com.algoforge.common.exception.UnauthorizedOperationException;
import com.algoforge.common.mapping.MappingSupport;
import com.algoforge.common.validation.ValidUuid;
import com.algoforge.entity.PortfolioEntity;
import com.algoforge.enums.AccountScope;
import com.algoforge.repository.PortfolioRepository;
import com.algoforge.service.execution.paper.PaperEvidenceCollectionService;
import com.algoforge.service.execution.paper.PaperExecutionQualityService;
import com.algoforge.service.execution.paper.PaperMarketDataHealthService;
import com.algoforge.service.execution.paper.PaperOperationalNotificationService;
import com.algoforge.service.execution.paper.PaperOperationalReconciliationService;
import com.algoforge.service.execution.paper.PaperOperationalRiskService;
import com.algoforge.service.execution.paper.PaperOperationsOrchestrationService;
import com.algoforge.service.execution.paper.dto.PaperOperationsDtos.ExecutionQualityMetricsResponse;
import com.algoforge.service.execution.paper.dto.PaperOperationsDtos.GeneratePaperReportRequest;
import com.algoforge.service.execution.paper.dto.PaperOperationsDtos.InstrumentFeedHealthItem;
import com.algoforge.service.execution.paper.dto.PaperOperationsDtos.MarketDataHealthSummaryResponse;
import com.algoforge.service.execution.paper.dto.PaperOperationsDtos.PaperDailyPnlRecordResponse;
import com.algoforge.service.execution.paper.dto.PaperOperationsDtos.PaperEmergencyCloseResponse;
import com.algoforge.service.execution.paper.dto.PaperOperationsDtos.PaperOperationEvidenceResponse;
import com.algoforge.service.execution.paper.dto.PaperOperationsDtos.PaperOperationReportResponse;
import com.algoforge.service.execution.paper.dto.PaperOperationsDtos.PaperOperationalAlertDispatchResponse;
import com.algoforge.service.execution.paper.dto.PaperOperationsDtos.PaperOperationalReconciliationRunResponse;
import com.algoforge.service.execution.paper.dto.PaperOperationsDtos.PaperOperationsOverviewResponse;
import com.algoforge.service.execution.paper.dto.PaperOperationsDtos.PaperPortfolioRiskSummaryResponse;
import com.algoforge.service.execution.paper.dto.PaperOperationsDtos.RecordMarketObservationRequest;
import com.algoforge.service.execution.paper.dto.PaperOperationsDtos.TriggerPaperEmergencyCloseRequest;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.PaperTradingSessionResponse;
import com.algoforge.service.identity.AuthenticatedUserPrincipal;
import com.algoforge.service.identity.RbacConstants;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Secured REST controller for Phase 16.4.3.9 Controlled Forward Paper-Trading Operations:
 * feed health, execution quality, portfolio/strategy risk, controlled PAPER emergency close,
 * daily P&amp;L reconciliation, SHA-256 evidence, reproducible reports, and multi-channel alerts.
 */
@Validated
@RestController
@RequestMapping("/api/v1/paper/operations")
public class PaperOperationsController {

    private static final int MAX_PAGE_SIZE = 100;

    private final PaperOperationsOrchestrationService orchestrationService;
    private final PaperMarketDataHealthService marketDataHealthService;
    private final PaperExecutionQualityService executionQualityService;
    private final PaperOperationalRiskService riskService;
    private final PaperOperationalReconciliationService reconciliationService;
    private final PaperEvidenceCollectionService evidenceService;
    private final PaperOperationalNotificationService notificationService;
    private final PortfolioRepository portfolioRepository;

    public PaperOperationsController(
        PaperOperationsOrchestrationService orchestrationService,
        PaperMarketDataHealthService marketDataHealthService,
        PaperExecutionQualityService executionQualityService,
        PaperOperationalRiskService riskService,
        PaperOperationalReconciliationService reconciliationService,
        PaperEvidenceCollectionService evidenceService,
        PaperOperationalNotificationService notificationService,
        PortfolioRepository portfolioRepository
    ) {
        this.orchestrationService = orchestrationService;
        this.marketDataHealthService = marketDataHealthService;
        this.executionQualityService = executionQualityService;
        this.riskService = riskService;
        this.reconciliationService = reconciliationService;
        this.evidenceService = evidenceService;
        this.notificationService = notificationService;
        this.portfolioRepository = portfolioRepository;
    }

    @GetMapping("/{portfolioUuid}/overview")
    @PreAuthorize("hasAuthority('PAPER_READ')")
    public ResponseEntity<ApiResponse<PaperOperationsOverviewResponse>> getOverview(
        @PathVariable @ValidUuid String portfolioUuid,
        @RequestParam(required = false) String currency,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        String corrId = httpRequest.getHeader("X-Correlation-Id");
        return ResponseEntity.ok(ApiResponse.ok(
            orchestrationService.getOperationsOverview(
                MappingSupport.parseUuid(portfolioUuid, "portfolioUuid"),
                currency,
                principal.userId(),
                hasAuditRead(principal)
            ),
            corrId
        ));
    }

    @GetMapping("/market-data/health")
    @PreAuthorize("hasAnyAuthority('PAPER_READ','SYSTEM_MONITOR_READ')")
    public ResponseEntity<ApiResponse<MarketDataHealthSummaryResponse>> getMarketDataHealth(
        HttpServletRequest httpRequest
    ) {
        String corrId = httpRequest.getHeader("X-Correlation-Id");
        return ResponseEntity.ok(ApiResponse.ok(
            marketDataHealthService.getHealthSummary(),
            corrId
        ));
    }

    @PostMapping("/market-data/observations")
    @PreAuthorize("hasAnyAuthority('PAPER_TRADE_EXECUTE','SYSTEM_MONITOR_READ')")
    public ResponseEntity<ApiResponse<InstrumentFeedHealthItem>> recordMarketObservation(
        @Valid @RequestBody RecordMarketObservationRequest request,
        @RequestParam(required = false) @ValidUuid String portfolioUuid,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        String corrId = httpRequest.getHeader("X-Correlation-Id");
        PortfolioEntity optionalPortfolio = null;
        if (portfolioUuid != null && !portfolioUuid.isBlank()) {
            PortfolioEntity found = portfolioRepository.findByExternalUuid(
                    MappingSupport.parseUuid(portfolioUuid, "portfolioUuid"))
                .orElseThrow(() -> new ResourceNotFoundException("Paper portfolio was not found."));
            if (found.getAccountScope() != AccountScope.PAPER) {
                throw new BusinessRuleViolationException(
                    "PAPER_SCOPE_REQUIRED",
                    "Portfolio-scoped market observations require a PAPER portfolio."
                );
            }
            if (principal == null || !found.getUser().getId().equals(principal.userId())) {
                throw new UnauthorizedOperationException(
                    "PAPER_PORTFOLIO_OWNERSHIP_REQUIRED",
                    "You do not have permission to record market observations for another user's portfolio."
                );
            }
            optionalPortfolio = found;
        }
        return ResponseEntity.ok(ApiResponse.ok(
            marketDataHealthService.recordObservation(request, optionalPortfolio, principal.userId(), corrId),
            corrId
        ));
    }

    @PostMapping("/{portfolioUuid}/sessions/recover")
    @PreAuthorize("hasAuthority('PAPER_TRADE_EXECUTE')")
    public ResponseEntity<ApiResponse<List<PaperTradingSessionResponse>>> recoverSessions(
        @PathVariable @ValidUuid String portfolioUuid,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        String corrId = httpRequest.getHeader("X-Correlation-Id");
        return ResponseEntity.ok(ApiResponse.ok(
            orchestrationService.recoverSessionsAfterRestart(
                MappingSupport.parseUuid(portfolioUuid, "portfolioUuid"),
                principal.userId(),
                resolveClientIp(httpRequest),
                corrId
            ),
            corrId
        ));
    }

    @GetMapping("/{portfolioUuid}/execution-quality")
    @PreAuthorize("hasAuthority('PAPER_READ')")
    public ResponseEntity<ApiResponse<ExecutionQualityMetricsResponse>> getExecutionQuality(
        @PathVariable @ValidUuid String portfolioUuid,
        @RequestParam(required = false) String currency,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        String corrId = httpRequest.getHeader("X-Correlation-Id");
        return ResponseEntity.ok(ApiResponse.ok(
            executionQualityService.computeExecutionQuality(
                MappingSupport.parseUuid(portfolioUuid, "portfolioUuid"),
                currency,
                principal.userId(),
                hasAuditRead(principal)
            ),
            corrId
        ));
    }

    @GetMapping("/{portfolioUuid}/risk-summary")
    @PreAuthorize("hasAnyAuthority('PAPER_READ','RISK_READ')")
    public ResponseEntity<ApiResponse<PaperPortfolioRiskSummaryResponse>> getRiskSummary(
        @PathVariable @ValidUuid String portfolioUuid,
        @RequestParam(required = false) String currency,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        String corrId = httpRequest.getHeader("X-Correlation-Id");
        return ResponseEntity.ok(ApiResponse.ok(
            riskService.computeRiskSummary(
                MappingSupport.parseUuid(portfolioUuid, "portfolioUuid"),
                currency,
                principal.userId(),
                hasAuditRead(principal)
            ),
            corrId
        ));
    }

    @PostMapping("/emergency-close")
    @PreAuthorize("hasAnyAuthority('KILL_SWITCH_TRIGGER','PAPER_TRADE_EXECUTE')")
    public ResponseEntity<ApiResponse<PaperEmergencyCloseResponse>> triggerPaperEmergencyClose(
        @Valid @RequestBody TriggerPaperEmergencyCloseRequest request,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        String corrId = httpRequest.getHeader("X-Correlation-Id");
        return ResponseEntity.ok(ApiResponse.ok(
            riskService.executeControlledPaperEmergencyClose(
                request,
                principal.userId(),
                principal.authorities(),
                resolveClientIp(httpRequest),
                corrId
            ),
            corrId
        ));
    }

    @PostMapping("/{portfolioUuid}/reconcile")
    @PreAuthorize("hasAnyAuthority('PAPER_TRADE_EXECUTE','AUDIT_READ')")
    public ResponseEntity<ApiResponse<PaperOperationalReconciliationRunResponse>> runReconciliation(
        @PathVariable @ValidUuid String portfolioUuid,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateIst,
        @RequestParam(required = false) String currency,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        String corrId = httpRequest.getHeader("X-Correlation-Id");
        return ResponseEntity.ok(ApiResponse.ok(
            reconciliationService.runOperationalReconciliation(
                MappingSupport.parseUuid(portfolioUuid, "portfolioUuid"),
                dateIst,
                currency,
                principal.userId(),
                hasAuditRead(principal),
                resolveClientIp(httpRequest),
                corrId
            ),
            corrId
        ));
    }

    @GetMapping("/{portfolioUuid}/daily-pnl")
    @PreAuthorize("hasAuthority('PAPER_READ')")
    public ResponseEntity<ApiResponse<PagedData<PaperDailyPnlRecordResponse>>> listDailyPnl(
        @PathVariable @ValidUuid String portfolioUuid,
        @RequestParam(required = false) String currency,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "30") int size,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        String corrId = httpRequest.getHeader("X-Correlation-Id");
        return ResponseEntity.ok(ApiResponse.ok(
            reconciliationService.listDailyPnl(
                MappingSupport.parseUuid(portfolioUuid, "portfolioUuid"),
                currency,
                principal.userId(),
                hasAuditRead(principal),
                boundPage(page, size)
            ),
            corrId
        ));
    }

    @GetMapping("/{portfolioUuid}/evidence")
    @PreAuthorize("hasAnyAuthority('PAPER_READ','AUDIT_READ')")
    public ResponseEntity<ApiResponse<PagedData<PaperOperationEvidenceResponse>>> listEvidence(
        @PathVariable @ValidUuid String portfolioUuid,
        @RequestParam(required = false) String category,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "25") int size,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        String corrId = httpRequest.getHeader("X-Correlation-Id");
        return ResponseEntity.ok(ApiResponse.ok(
            evidenceService.listPortfolioEvidence(
                MappingSupport.parseUuid(portfolioUuid, "portfolioUuid"),
                category,
                principal.userId(),
                hasAuditRead(principal),
                Math.max(0, page),
                Math.max(1, Math.min(MAX_PAGE_SIZE, size))
            ),
            corrId
        ));
    }

    @PostMapping("/reports")
    @PreAuthorize("hasAnyAuthority('PAPER_TRADE_EXECUTE','AUDIT_READ')")
    public ResponseEntity<ApiResponse<PaperOperationReportResponse>> generateReport(
        @Valid @RequestBody GeneratePaperReportRequest request,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        String corrId = httpRequest.getHeader("X-Correlation-Id");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(
            orchestrationService.generateOperationalReport(
                request,
                principal.userId(),
                hasAuditRead(principal),
                resolveClientIp(httpRequest),
                corrId
            ),
            corrId
        ));
    }

    @GetMapping("/{portfolioUuid}/reports")
    @PreAuthorize("hasAnyAuthority('PAPER_READ','AUDIT_READ')")
    public ResponseEntity<ApiResponse<PagedData<PaperOperationReportResponse>>> listReports(
        @PathVariable @ValidUuid String portfolioUuid,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        String corrId = httpRequest.getHeader("X-Correlation-Id");
        return ResponseEntity.ok(ApiResponse.ok(
            evidenceService.listPortfolioReports(
                MappingSupport.parseUuid(portfolioUuid, "portfolioUuid"),
                null,
                principal.userId(),
                hasAuditRead(principal),
                Math.max(0, page),
                Math.max(1, Math.min(MAX_PAGE_SIZE, size))
            ),
            corrId
        ));
    }

    @GetMapping("/alerts")
    @PreAuthorize("hasAuthority('PAPER_READ')")
    public ResponseEntity<ApiResponse<PagedData<PaperOperationalAlertDispatchResponse>>> listRecentAlerts(
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        String corrId = httpRequest.getHeader("X-Correlation-Id");
        return ResponseEntity.ok(ApiResponse.ok(
            notificationService.listRecentDispatches(
                principal.userId(),
                Math.max(0, page),
                Math.max(1, Math.min(MAX_PAGE_SIZE, size))
            ),
            corrId
        ));
    }

    private static Pageable boundPage(int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(MAX_PAGE_SIZE, size));
        return PageRequest.of(safePage, safeSize);
    }

    private static boolean hasAuditRead(AuthenticatedUserPrincipal principal) {
        return principal != null && principal.authorities().stream()
            .anyMatch(a -> RbacConstants.PERM_AUDIT_READ.equals(a.getAuthority()));
    }

    private static String resolveClientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}
