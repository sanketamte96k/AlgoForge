package com.algoforge.web.execution.paper;

import com.algoforge.common.api.ApiResponse;
import com.algoforge.common.api.PagedData;
import com.algoforge.common.mapping.MappingSupport;
import com.algoforge.common.validation.ValidUuid;
import com.algoforge.service.execution.paper.PaperExecutionSimulator;
import com.algoforge.service.execution.paper.PaperFillService;
import com.algoforge.service.execution.paper.PaperOrderService;
import com.algoforge.service.execution.paper.PaperPositionService;
import com.algoforge.service.execution.paper.PaperTradingMetricsService;
import com.algoforge.service.execution.paper.PaperTradingReconciliationService;
import com.algoforge.service.execution.paper.PaperTradingService;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.ApplyPaperFundingRequest;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.CancelPaperOrderRequest;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.CaptureMarkToMarketRequest;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.MarkPaperOrderAmbiguousRequest;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.PaperOrderFillResponse;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.PaperOrderResponse;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.PaperPositionResponse;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.PaperReconciliationReportResponse;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.PaperTradingMetricsResponse;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.PaperTradingSessionResponse;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.RecoverPaperOrderRequest;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.SessionLifecycleActionRequest;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.SimulatePaperOrderRequest;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.StartPaperTradingSessionRequest;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.SubmitPaperEntryRequest;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.SubmitPaperExitRequest;
import com.algoforge.service.identity.AuthenticatedUserPrincipal;
import com.algoforge.service.identity.RbacConstants;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.time.LocalDate;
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

/** Thin REST controller for Domain G simulated paper trading sessions, orders, fills, positions, reconciliation, and metrics. */
@Validated
@RestController
@RequestMapping("/api/v1/paper")
public class PaperTradingController {

    private static final int MAX_PAGE_SIZE = 100;

    private final PaperTradingService paperTradingService;
    private final PaperOrderService paperOrderService;
    private final PaperExecutionSimulator paperExecutionSimulator;
    private final PaperFillService paperFillService;
    private final PaperPositionService paperPositionService;
    private final PaperTradingReconciliationService reconciliationService;
    private final PaperTradingMetricsService metricsService;

    public PaperTradingController(
        PaperTradingService paperTradingService,
        PaperOrderService paperOrderService,
        PaperExecutionSimulator paperExecutionSimulator,
        PaperFillService paperFillService,
        PaperPositionService paperPositionService,
        PaperTradingReconciliationService reconciliationService,
        PaperTradingMetricsService metricsService
    ) {
        this.paperTradingService = paperTradingService;
        this.paperOrderService = paperOrderService;
        this.paperExecutionSimulator = paperExecutionSimulator;
        this.paperFillService = paperFillService;
        this.paperPositionService = paperPositionService;
        this.reconciliationService = reconciliationService;
        this.metricsService = metricsService;
    }

    @PostMapping("/sessions")
    @PreAuthorize("hasAuthority('STRATEGY_DEPLOY_PAPER')")
    public ResponseEntity<ApiResponse<PaperTradingSessionResponse>> startSession(
        @Valid @RequestBody StartPaperTradingSessionRequest request,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        String corrId = httpRequest.getHeader("X-Correlation-Id");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(
            paperTradingService.startSession(request, principal.userId(), resolveClientIp(httpRequest), corrId),
            corrId
        ));
    }

    @PostMapping("/sessions/{sessionUuid}/pause")
    @PreAuthorize("hasAuthority('PAPER_TRADE_EXECUTE')")
    public ResponseEntity<ApiResponse<PaperTradingSessionResponse>> pauseSession(
        @PathVariable @ValidUuid String sessionUuid,
        @Valid @RequestBody SessionLifecycleActionRequest request,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        String corrId = httpRequest.getHeader("X-Correlation-Id");
        return ResponseEntity.ok(ApiResponse.ok(
            paperTradingService.pauseSession(
                MappingSupport.parseUuid(sessionUuid, "sessionUuid"),
                request, principal.userId(), resolveClientIp(httpRequest), corrId
            ),
            corrId
        ));
    }

    @PostMapping("/sessions/{sessionUuid}/resume")
    @PreAuthorize("hasAuthority('PAPER_TRADE_EXECUTE')")
    public ResponseEntity<ApiResponse<PaperTradingSessionResponse>> resumeSession(
        @PathVariable @ValidUuid String sessionUuid,
        @Valid @RequestBody SessionLifecycleActionRequest request,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        String corrId = httpRequest.getHeader("X-Correlation-Id");
        return ResponseEntity.ok(ApiResponse.ok(
            paperTradingService.resumeSession(
                MappingSupport.parseUuid(sessionUuid, "sessionUuid"),
                request, principal.userId(), resolveClientIp(httpRequest), corrId
            ),
            corrId
        ));
    }

    @PostMapping("/sessions/{sessionUuid}/stop")
    @PreAuthorize("hasAuthority('PAPER_TRADE_EXECUTE')")
    public ResponseEntity<ApiResponse<PaperTradingSessionResponse>> stopSession(
        @PathVariable @ValidUuid String sessionUuid,
        @Valid @RequestBody SessionLifecycleActionRequest request,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        String corrId = httpRequest.getHeader("X-Correlation-Id");
        return ResponseEntity.ok(ApiResponse.ok(
            paperTradingService.stopSession(
                MappingSupport.parseUuid(sessionUuid, "sessionUuid"),
                request, principal.userId(), principal.authorities(), resolveClientIp(httpRequest), corrId
            ),
            corrId
        ));
    }

    @GetMapping("/sessions/{sessionUuid}")
    @PreAuthorize("hasAuthority('PAPER_READ')")
    public ResponseEntity<ApiResponse<PaperTradingSessionResponse>> getSession(
        @PathVariable @ValidUuid String sessionUuid,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            paperTradingService.getSession(
                MappingSupport.parseUuid(sessionUuid, "sessionUuid"),
                principal.userId(), hasAuditRead(principal)
            ),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @GetMapping("/portfolios/{portfolioUuid}/sessions")
    @PreAuthorize("hasAuthority('PAPER_READ')")
    public ResponseEntity<ApiResponse<PagedData<PaperTradingSessionResponse>>> listSessions(
        @PathVariable @ValidUuid String portfolioUuid,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            paperTradingService.listSessions(
                MappingSupport.parseUuid(portfolioUuid, "portfolioUuid"),
                principal.userId(), hasAuditRead(principal), boundedPageable(page, size)
            ),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @PostMapping("/orders/entry")
    @PreAuthorize("hasAuthority('PAPER_TRADE_EXECUTE')")
    public ResponseEntity<ApiResponse<PaperOrderResponse>> submitEntryOrder(
        @Valid @RequestBody SubmitPaperEntryRequest request,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        String corrId = httpRequest.getHeader("X-Correlation-Id");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(
            paperTradingService.submitEntrySignal(
                request, principal.userId(), principal.authorities(), resolveClientIp(httpRequest), corrId
            ),
            corrId
        ));
    }

    @PostMapping("/orders/exit")
    @PreAuthorize("hasAuthority('PAPER_TRADE_EXECUTE')")
    public ResponseEntity<ApiResponse<PaperOrderResponse>> submitExitOrder(
        @Valid @RequestBody SubmitPaperExitRequest request,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        String corrId = httpRequest.getHeader("X-Correlation-Id");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(
            paperTradingService.submitExitOrder(
                request, principal.userId(), resolveClientIp(httpRequest), corrId
            ),
            corrId
        ));
    }

    @PostMapping("/orders/{orderUuid}/acknowledge")
    @PreAuthorize("hasAuthority('PAPER_TRADE_EXECUTE')")
    public ResponseEntity<ApiResponse<PaperOrderResponse>> acknowledgeOrder(
        @PathVariable @ValidUuid String orderUuid,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        String corrId = httpRequest.getHeader("X-Correlation-Id");
        return ResponseEntity.ok(ApiResponse.ok(
            paperOrderService.acknowledgeOrder(
                MappingSupport.parseUuid(orderUuid, "orderUuid"),
                principal.userId(), resolveClientIp(httpRequest), corrId
            ),
            corrId
        ));
    }

    @PostMapping("/orders/{orderUuid}/simulate")
    @PreAuthorize("hasAuthority('PAPER_TRADE_EXECUTE')")
    public ResponseEntity<ApiResponse<PaperOrderFillResponse>> simulateExecution(
        @PathVariable @ValidUuid String orderUuid,
        @Valid @RequestBody SimulatePaperOrderRequest request,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        String corrId = httpRequest.getHeader("X-Correlation-Id");
        return ResponseEntity.ok(ApiResponse.ok(
            paperExecutionSimulator.simulateExecution(
                MappingSupport.parseUuid(orderUuid, "orderUuid"),
                request, principal.userId(), principal.authorities(), resolveClientIp(httpRequest), corrId
            ),
            corrId
        ));
    }

    @PostMapping("/orders/{orderUuid}/cancel")
    @PreAuthorize("hasAuthority('PAPER_TRADE_EXECUTE')")
    public ResponseEntity<ApiResponse<PaperOrderResponse>> cancelOrder(
        @PathVariable @ValidUuid String orderUuid,
        @Valid @RequestBody CancelPaperOrderRequest request,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        String corrId = httpRequest.getHeader("X-Correlation-Id");
        return ResponseEntity.ok(ApiResponse.ok(
            paperOrderService.cancelOrder(
                MappingSupport.parseUuid(orderUuid, "orderUuid"),
                request, principal.userId(), principal.authorities(), resolveClientIp(httpRequest), corrId
            ),
            corrId
        ));
    }

    @PostMapping("/orders/{orderUuid}/mark-unknown")
    @PreAuthorize("hasAuthority('PAPER_TRADE_EXECUTE')")
    public ResponseEntity<ApiResponse<PaperOrderResponse>> markUnknown(
        @PathVariable @ValidUuid String orderUuid,
        @Valid @RequestBody MarkPaperOrderAmbiguousRequest request,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        String corrId = httpRequest.getHeader("X-Correlation-Id");
        return ResponseEntity.ok(ApiResponse.ok(
            paperOrderService.markOrderAmbiguousUnknown(
                MappingSupport.parseUuid(orderUuid, "orderUuid"),
                request, principal.userId(), resolveClientIp(httpRequest), corrId
            ),
            corrId
        ));
    }

    @PostMapping("/orders/{orderUuid}/recover-unknown")
    @PreAuthorize("hasAuthority('PAPER_TRADE_EXECUTE')")
    public ResponseEntity<ApiResponse<PaperOrderResponse>> recoverUnknown(
        @PathVariable @ValidUuid String orderUuid,
        @Valid @RequestBody RecoverPaperOrderRequest request,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        String corrId = httpRequest.getHeader("X-Correlation-Id");
        return ResponseEntity.ok(ApiResponse.ok(
            reconciliationService.resolveAmbiguousOrder(
                MappingSupport.parseUuid(orderUuid, "orderUuid"),
                request, principal.userId(), principal.authorities(), resolveClientIp(httpRequest), corrId
            ),
            corrId
        ));
    }

    @GetMapping("/orders/{orderUuid}")
    @PreAuthorize("hasAuthority('PAPER_READ')")
    public ResponseEntity<ApiResponse<PaperOrderResponse>> getOrder(
        @PathVariable @ValidUuid String orderUuid,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            paperOrderService.getOrder(
                MappingSupport.parseUuid(orderUuid, "orderUuid"),
                principal.userId(), hasAuditRead(principal)
            ),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @GetMapping("/portfolios/{portfolioUuid}/orders")
    @PreAuthorize("hasAuthority('PAPER_READ')")
    public ResponseEntity<ApiResponse<PagedData<PaperOrderResponse>>> listOrders(
        @PathVariable @ValidUuid String portfolioUuid,
        @RequestParam(defaultValue = "false") boolean openOnly,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            paperOrderService.listOrders(
                MappingSupport.parseUuid(portfolioUuid, "portfolioUuid"),
                openOnly, principal.userId(), hasAuditRead(principal), boundedPageable(page, size)
            ),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @GetMapping("/orders/{orderUuid}/fills")
    @PreAuthorize("hasAuthority('PAPER_READ')")
    public ResponseEntity<ApiResponse<PagedData<PaperOrderFillResponse>>> listOrderFills(
        @PathVariable @ValidUuid String orderUuid,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            paperFillService.listFillsForOrder(
                MappingSupport.parseUuid(orderUuid, "orderUuid"),
                principal.userId(), hasAuditRead(principal), boundedPageable(page, size)
            ),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @PostMapping("/positions/funding")
    @PreAuthorize("hasAuthority('PAPER_TRADE_EXECUTE')")
    public ResponseEntity<ApiResponse<PaperPositionResponse>> applyFunding(
        @Valid @RequestBody ApplyPaperFundingRequest request,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        String corrId = httpRequest.getHeader("X-Correlation-Id");
        return ResponseEntity.ok(ApiResponse.ok(
            paperPositionService.applyFundingSettlement(
                request, principal.userId(), principal.authorities(), resolveClientIp(httpRequest), corrId
            ),
            corrId
        ));
    }

    @PostMapping("/positions/mark-to-market")
    @PreAuthorize("hasAuthority('PAPER_TRADE_EXECUTE')")
    public ResponseEntity<ApiResponse<PaperPositionResponse>> captureMarkToMarket(
        @Valid @RequestBody CaptureMarkToMarketRequest request,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        String corrId = httpRequest.getHeader("X-Correlation-Id");
        return ResponseEntity.ok(ApiResponse.ok(
            paperPositionService.captureMarkToMarket(
                request, principal.userId(), resolveClientIp(httpRequest), corrId
            ),
            corrId
        ));
    }

    @GetMapping("/portfolios/{portfolioUuid}/positions")
    @PreAuthorize("hasAuthority('PAPER_READ')")
    public ResponseEntity<ApiResponse<PagedData<PaperPositionResponse>>> listPositions(
        @PathVariable @ValidUuid String portfolioUuid,
        @RequestParam(defaultValue = "false") boolean openOnly,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            paperPositionService.listPositions(
                MappingSupport.parseUuid(portfolioUuid, "portfolioUuid"),
                openOnly, principal.userId(), hasAuditRead(principal), boundedPageable(page, size)
            ),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @GetMapping("/portfolios/{portfolioUuid}/reconcile")
    @PreAuthorize("hasAuthority('PAPER_READ')")
    public ResponseEntity<ApiResponse<PaperReconciliationReportResponse>> reconcile(
        @PathVariable @ValidUuid String portfolioUuid,
        @RequestParam(required = false) String currency,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        String corrId = httpRequest.getHeader("X-Correlation-Id");
        return ResponseEntity.ok(ApiResponse.ok(
            reconciliationService.reconcilePortfolio(
                MappingSupport.parseUuid(portfolioUuid, "portfolioUuid"),
                currency, principal.userId(), hasAuditRead(principal), resolveClientIp(httpRequest), corrId
            ),
            corrId
        ));
    }

    @GetMapping("/portfolios/{portfolioUuid}/metrics")
    @PreAuthorize("hasAuthority('PAPER_READ')")
    public ResponseEntity<ApiResponse<PaperTradingMetricsResponse>> metrics(
        @PathVariable @ValidUuid String portfolioUuid,
        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate istDate,
        @RequestParam(required = false) String currency,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            metricsService.computeMetrics(
                MappingSupport.parseUuid(portfolioUuid, "portfolioUuid"),
                istDate, currency, principal.userId(), hasAuditRead(principal)
            ),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @PostMapping("/portfolios/{portfolioUuid}/snapshots")
    @PreAuthorize("hasAuthority('PAPER_TRADE_EXECUTE')")
    public ResponseEntity<ApiResponse<Void>> captureSnapshot(
        @PathVariable @ValidUuid String portfolioUuid,
        @RequestParam(required = false) @ValidUuid String sessionUuid,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        String corrId = httpRequest.getHeader("X-Correlation-Id");
        UUID parsedSession = (sessionUuid == null || sessionUuid.isBlank())
            ? null
            : MappingSupport.parseUuid(sessionUuid, "sessionUuid");
        metricsService.capturePortfolioSnapshot(
            MappingSupport.parseUuid(portfolioUuid, "portfolioUuid"),
            parsedSession, principal.userId(), resolveClientIp(httpRequest), corrId
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(null, corrId));
    }

    private static boolean hasAuditRead(AuthenticatedUserPrincipal principal) {
        return principal != null && principal.authorities().stream()
            .anyMatch(a -> RbacConstants.PERM_AUDIT_READ.equals(a.getAuthority()));
    }

    private static Pageable boundedPageable(int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(size, MAX_PAGE_SIZE));
        return PageRequest.of(safePage, safeSize);
    }

    private static String resolveClientIp(HttpServletRequest request) {
        String remoteAddr = request.getRemoteAddr();
        return (remoteAddr == null || remoteAddr.isBlank()) ? "0.0.0.0" : remoteAddr;
    }
}
