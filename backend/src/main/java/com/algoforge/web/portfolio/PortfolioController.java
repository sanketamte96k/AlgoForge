package com.algoforge.web.portfolio;

import com.algoforge.common.api.ApiResponse;
import com.algoforge.common.api.PagedData;
import com.algoforge.common.mapping.MappingSupport;
import com.algoforge.common.validation.ValidUuid;
import com.algoforge.enums.AccountScope;
import com.algoforge.service.identity.AuthenticatedUserPrincipal;
import com.algoforge.service.identity.RbacConstants;
import com.algoforge.service.portfolio.DailyPnlService;
import com.algoforge.service.portfolio.PortfolioAccountService;
import com.algoforge.service.portfolio.PortfolioAllocationService;
import com.algoforge.service.portfolio.PortfolioLedgerService;
import com.algoforge.service.portfolio.PortfolioPositionService;
import com.algoforge.service.portfolio.PortfolioReconciliationService;
import com.algoforge.service.portfolio.dto.PortfolioDtos.AssetAllocationResponse;
import com.algoforge.service.portfolio.dto.PortfolioDtos.CreatePortfolioRequest;
import com.algoforge.service.portfolio.dto.PortfolioDtos.DailyPnlResponse;
import com.algoforge.service.portfolio.dto.PortfolioDtos.PortfolioBalanceSummaryResponse;
import com.algoforge.service.portfolio.dto.PortfolioDtos.PortfolioExposureSummaryResponse;
import com.algoforge.service.portfolio.dto.PortfolioDtos.PortfolioLifecycleRequest;
import com.algoforge.service.portfolio.dto.PortfolioDtos.PortfolioPositionSummaryResponse;
import com.algoforge.service.portfolio.dto.PortfolioDtos.PortfolioResponse;
import com.algoforge.service.portfolio.dto.PortfolioDtos.PortfolioTransactionResponse;
import com.algoforge.service.portfolio.dto.PortfolioDtos.PostPortfolioTransactionRequest;
import com.algoforge.service.portfolio.dto.PortfolioDtos.ReconciliationReportResponse;
import com.algoforge.service.portfolio.dto.PortfolioDtos.ReversePortfolioTransactionRequest;
import com.algoforge.service.portfolio.dto.PortfolioDtos.UpdatePortfolioMetadataRequest;
import com.algoforge.service.portfolio.dto.PortfolioDtos.UpsertAllocationRequest;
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
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Thin REST controller for Domain H portfolios, ledger posting/reversals, allocations, positions, IST P&L, and reconciliation. */
@Validated
@RestController
@RequestMapping("/api/v1/portfolios")
public class PortfolioController {

    private static final int MAX_PAGE_SIZE = 100;

    private final PortfolioAccountService accountService;
    private final PortfolioLedgerService ledgerService;
    private final PortfolioAllocationService allocationService;
    private final PortfolioPositionService positionService;
    private final DailyPnlService dailyPnlService;
    private final PortfolioReconciliationService reconciliationService;

    public PortfolioController(
        PortfolioAccountService accountService,
        PortfolioLedgerService ledgerService,
        PortfolioAllocationService allocationService,
        PortfolioPositionService positionService,
        DailyPnlService dailyPnlService,
        PortfolioReconciliationService reconciliationService
    ) {
        this.accountService = accountService;
        this.ledgerService = ledgerService;
        this.allocationService = allocationService;
        this.positionService = positionService;
        this.dailyPnlService = dailyPnlService;
        this.reconciliationService = reconciliationService;
    }

    @PostMapping
    @PreAuthorize("hasAnyAuthority('PAPER_TRADE_EXECUTE','CREDENTIAL_MANAGE','USER_MANAGE')")
    public ResponseEntity<ApiResponse<PortfolioResponse>> createPortfolio(
        @Valid @RequestBody CreatePortfolioRequest request,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        String correlationId = httpRequest.getHeader("X-Correlation-Id");
        PortfolioResponse created = accountService.createPortfolio(
            request,
            principal.userId(),
            principal.authorities(),
            resolveClientIp(httpRequest),
            correlationId
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(created, correlationId));
    }

    @GetMapping
    @PreAuthorize("hasAuthority('PORTFOLIO_READ')")
    public ResponseEntity<ApiResponse<PagedData<PortfolioResponse>>> listPortfolios(
        @RequestParam(required = false) AccountScope scope,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        PagedData<PortfolioResponse> result = accountService.listPortfolios(
            scope,
            principal.userId(),
            hasAuditRead(principal),
            boundedPageable(page, size)
        );
        return ResponseEntity.ok(ApiResponse.ok(result, httpRequest.getHeader("X-Correlation-Id")));
    }

    @GetMapping("/{portfolioUuid}")
    @PreAuthorize("hasAuthority('PORTFOLIO_READ')")
    public ResponseEntity<ApiResponse<PortfolioResponse>> getPortfolio(
        @PathVariable @ValidUuid String portfolioUuid,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        UUID uuid = MappingSupport.parseUuid(portfolioUuid, "portfolioUuid");
        return ResponseEntity.ok(ApiResponse.ok(
            accountService.getPortfolio(uuid, principal.userId(), hasAuditRead(principal)),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @PutMapping("/{portfolioUuid}")
    @PreAuthorize("hasAnyAuthority('PAPER_TRADE_EXECUTE','CREDENTIAL_MANAGE','USER_MANAGE')")
    public ResponseEntity<ApiResponse<PortfolioResponse>> updateMetadata(
        @PathVariable @ValidUuid String portfolioUuid,
        @Valid @RequestBody UpdatePortfolioMetadataRequest request,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        UUID uuid = MappingSupport.parseUuid(portfolioUuid, "portfolioUuid");
        String correlationId = httpRequest.getHeader("X-Correlation-Id");
        PortfolioResponse updated = accountService.updateMetadata(
            uuid,
            request,
            principal.userId(),
            principal.authorities(),
            resolveClientIp(httpRequest),
            correlationId
        );
        return ResponseEntity.ok(ApiResponse.ok(updated, correlationId));
    }

    @PostMapping("/{portfolioUuid}/activate")
    @PreAuthorize("hasAnyAuthority('PAPER_TRADE_EXECUTE','CREDENTIAL_MANAGE','USER_MANAGE')")
    public ResponseEntity<ApiResponse<PortfolioResponse>> activatePortfolio(
        @PathVariable @ValidUuid String portfolioUuid,
        @Valid @RequestBody PortfolioLifecycleRequest request,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        UUID uuid = MappingSupport.parseUuid(portfolioUuid, "portfolioUuid");
        String correlationId = httpRequest.getHeader("X-Correlation-Id");
        PortfolioResponse updated = accountService.setAccountActive(
            uuid,
            true,
            request.reason(),
            principal.userId(),
            principal.authorities(),
            resolveClientIp(httpRequest),
            correlationId
        );
        return ResponseEntity.ok(ApiResponse.ok(updated, correlationId));
    }

    @PostMapping("/{portfolioUuid}/disable")
    @PreAuthorize("hasAnyAuthority('PAPER_TRADE_EXECUTE','CREDENTIAL_MANAGE','USER_MANAGE')")
    public ResponseEntity<ApiResponse<PortfolioResponse>> disablePortfolio(
        @PathVariable @ValidUuid String portfolioUuid,
        @Valid @RequestBody PortfolioLifecycleRequest request,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        UUID uuid = MappingSupport.parseUuid(portfolioUuid, "portfolioUuid");
        String correlationId = httpRequest.getHeader("X-Correlation-Id");
        PortfolioResponse updated = accountService.setAccountActive(
            uuid,
            false,
            request.reason(),
            principal.userId(),
            principal.authorities(),
            resolveClientIp(httpRequest),
            correlationId
        );
        return ResponseEntity.ok(ApiResponse.ok(updated, correlationId));
    }

    @DeleteMapping("/{portfolioUuid}")
    @PreAuthorize("hasAnyAuthority('PAPER_TRADE_EXECUTE','CREDENTIAL_MANAGE','USER_MANAGE')")
    public ResponseEntity<ApiResponse<Void>> deletePortfolio(
        @PathVariable @ValidUuid String portfolioUuid,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        UUID uuid = MappingSupport.parseUuid(portfolioUuid, "portfolioUuid");
        accountService.deletePortfolio(uuid, principal.userId());
        return ResponseEntity.ok(ApiResponse.ok(null, httpRequest.getHeader("X-Correlation-Id")));
    }

    @GetMapping("/{portfolioUuid}/balance")
    @PreAuthorize("hasAuthority('PORTFOLIO_READ')")
    public ResponseEntity<ApiResponse<PortfolioBalanceSummaryResponse>> getBalanceSummary(
        @PathVariable @ValidUuid String portfolioUuid,
        @RequestParam(required = false) String currency,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        UUID uuid = MappingSupport.parseUuid(portfolioUuid, "portfolioUuid");
        return ResponseEntity.ok(ApiResponse.ok(
            ledgerService.getBalanceSummary(uuid, currency, principal.userId(), hasAuditRead(principal)),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @PostMapping("/{portfolioUuid}/transactions")
    @PreAuthorize("hasAnyAuthority('PAPER_TRADE_EXECUTE','LIVE_EXECUTION_CONTROL')")
    public ResponseEntity<ApiResponse<PortfolioTransactionResponse>> postTransaction(
        @PathVariable @ValidUuid String portfolioUuid,
        @Valid @RequestBody PostPortfolioTransactionRequest request,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        UUID uuid = MappingSupport.parseUuid(portfolioUuid, "portfolioUuid");
        String correlationId = httpRequest.getHeader("X-Correlation-Id");
        PortfolioTransactionResponse created = ledgerService.postTransaction(
            uuid,
            request,
            principal.userId(),
            principal.authorities(),
            resolveClientIp(httpRequest),
            correlationId
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(created, correlationId));
    }

    @PostMapping("/transactions/{txUuid}/reverse")
    @PreAuthorize("hasAuthority('LEDGER_REVERSAL')")
    public ResponseEntity<ApiResponse<PortfolioTransactionResponse>> reverseTransaction(
        @PathVariable @ValidUuid String txUuid,
        @Valid @RequestBody ReversePortfolioTransactionRequest request,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        UUID uuid = MappingSupport.parseUuid(txUuid, "txUuid");
        String correlationId = httpRequest.getHeader("X-Correlation-Id");
        PortfolioTransactionResponse created = ledgerService.reverseTransaction(
            uuid,
            request,
            principal.userId(),
            resolveClientIp(httpRequest),
            correlationId
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(created, correlationId));
    }

    @GetMapping("/{portfolioUuid}/transactions")
    @PreAuthorize("hasAuthority('PORTFOLIO_READ')")
    public ResponseEntity<ApiResponse<PagedData<PortfolioTransactionResponse>>> listTransactions(
        @PathVariable @ValidUuid String portfolioUuid,
        @RequestParam(required = false) String currency,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        UUID uuid = MappingSupport.parseUuid(portfolioUuid, "portfolioUuid");
        PagedData<PortfolioTransactionResponse> result = ledgerService.listTransactions(
            uuid,
            currency,
            principal.userId(),
            hasAuditRead(principal),
            boundedPageable(page, size)
        );
        return ResponseEntity.ok(ApiResponse.ok(result, httpRequest.getHeader("X-Correlation-Id")));
    }

    @PutMapping("/{portfolioUuid}/allocations")
    @PreAuthorize("hasAnyAuthority('PAPER_TRADE_EXECUTE','RISK_EDIT','CREDENTIAL_MANAGE','USER_MANAGE')")
    public ResponseEntity<ApiResponse<AssetAllocationResponse>> upsertAllocation(
        @PathVariable @ValidUuid String portfolioUuid,
        @Valid @RequestBody UpsertAllocationRequest request,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        UUID uuid = MappingSupport.parseUuid(portfolioUuid, "portfolioUuid");
        String correlationId = httpRequest.getHeader("X-Correlation-Id");
        AssetAllocationResponse saved = allocationService.upsertAllocation(
            uuid,
            request,
            principal.userId(),
            principal.authorities(),
            resolveClientIp(httpRequest),
            correlationId
        );
        return ResponseEntity.ok(ApiResponse.ok(saved, correlationId));
    }

    @GetMapping("/{portfolioUuid}/allocations")
    @PreAuthorize("hasAuthority('PORTFOLIO_READ')")
    public ResponseEntity<ApiResponse<PagedData<AssetAllocationResponse>>> listAllocations(
        @PathVariable @ValidUuid String portfolioUuid,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        UUID uuid = MappingSupport.parseUuid(portfolioUuid, "portfolioUuid");
        PagedData<AssetAllocationResponse> result = allocationService.listAllocations(
            uuid,
            principal.userId(),
            hasAuditRead(principal),
            boundedPageable(page, size)
        );
        return ResponseEntity.ok(ApiResponse.ok(result, httpRequest.getHeader("X-Correlation-Id")));
    }

    @GetMapping("/{portfolioUuid}/positions")
    @PreAuthorize("hasAuthority('PORTFOLIO_READ')")
    public ResponseEntity<ApiResponse<PagedData<PortfolioPositionSummaryResponse>>> listPositions(
        @PathVariable @ValidUuid String portfolioUuid,
        @RequestParam(required = false) AccountScope expectedScope,
        @RequestParam(defaultValue = "false") boolean openOnly,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        UUID uuid = MappingSupport.parseUuid(portfolioUuid, "portfolioUuid");
        PagedData<PortfolioPositionSummaryResponse> result = positionService.listPositions(
            uuid,
            expectedScope,
            openOnly,
            principal.userId(),
            hasAuditRead(principal),
            boundedPageable(page, size)
        );
        return ResponseEntity.ok(ApiResponse.ok(result, httpRequest.getHeader("X-Correlation-Id")));
    }

    @GetMapping("/{portfolioUuid}/exposure")
    @PreAuthorize("hasAuthority('PORTFOLIO_READ')")
    public ResponseEntity<ApiResponse<PortfolioExposureSummaryResponse>> getExposureSummary(
        @PathVariable @ValidUuid String portfolioUuid,
        @RequestParam(required = false) AccountScope expectedScope,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        UUID uuid = MappingSupport.parseUuid(portfolioUuid, "portfolioUuid");
        return ResponseEntity.ok(ApiResponse.ok(
            positionService.getExposureSummary(uuid, expectedScope, principal.userId(), hasAuditRead(principal)),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @GetMapping("/{portfolioUuid}/pnl/daily")
    @PreAuthorize("hasAuthority('PORTFOLIO_READ')")
    public ResponseEntity<ApiResponse<DailyPnlResponse>> getDailyPnl(
        @PathVariable @ValidUuid String portfolioUuid,
        @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate istDate,
        @RequestParam(required = false) String currency,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        UUID uuid = MappingSupport.parseUuid(portfolioUuid, "portfolioUuid");
        return ResponseEntity.ok(ApiResponse.ok(
            dailyPnlService.computeDailyPnl(uuid, istDate, currency, principal.userId(), hasAuditRead(principal)),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @PostMapping("/{portfolioUuid}/reconcile")
    @PreAuthorize("hasAuthority('PORTFOLIO_READ')")
    public ResponseEntity<ApiResponse<ReconciliationReportResponse>> reconcilePortfolio(
        @PathVariable @ValidUuid String portfolioUuid,
        @RequestParam(required = false) String currency,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        UUID uuid = MappingSupport.parseUuid(portfolioUuid, "portfolioUuid");
        String correlationId = httpRequest.getHeader("X-Correlation-Id");
        return ResponseEntity.ok(ApiResponse.ok(
            reconciliationService.reconcilePortfolio(
                uuid,
                currency,
                principal.userId(),
                hasAuditRead(principal),
                resolveClientIp(httpRequest),
                correlationId
            ),
            correlationId
        ));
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
