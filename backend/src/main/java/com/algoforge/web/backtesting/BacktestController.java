package com.algoforge.web.backtesting;

import com.algoforge.common.api.ApiResponse;
import com.algoforge.common.api.PagedData;
import com.algoforge.enums.BacktestStatus;
import com.algoforge.service.backtesting.BacktestExecutionService;
import com.algoforge.service.backtesting.BacktestQueryService;
import com.algoforge.service.backtesting.dto.BacktestingDtos.BacktestEquityPointResponse;
import com.algoforge.service.backtesting.dto.BacktestingDtos.BacktestMetricsResponse;
import com.algoforge.service.backtesting.dto.BacktestingDtos.BacktestRiskEventResponse;
import com.algoforge.service.backtesting.dto.BacktestingDtos.BacktestRunResponse;
import com.algoforge.service.backtesting.dto.BacktestingDtos.BacktestTradeResponse;
import com.algoforge.service.backtesting.dto.BacktestingDtos.BacktestVersionComparisonResponse;
import com.algoforge.service.backtesting.dto.BacktestingDtos.CreateBacktestRunRequest;
import com.algoforge.service.backtesting.dto.BacktestingDtos.CreateWalkForwardRequest;
import com.algoforge.service.backtesting.dto.BacktestingDtos.WalkForwardRunResponse;
import com.algoforge.service.identity.AuthenticatedUserPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import java.util.UUID;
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
 * Secured REST API for Phase 16.4.3.6 Hybrid Backtesting and Walk-Forward research.
 * Strictly isolated from paper/live execution; enforces RESEARCH_READ / RESEARCH_EXECUTE RBAC.
 */
@Validated
@RestController
@RequestMapping("/api/v1/backtesting")
public class BacktestController {

    private final BacktestExecutionService executionService;
    private final BacktestQueryService queryService;

    public BacktestController(
        BacktestExecutionService executionService,
        BacktestQueryService queryService
    ) {
        this.executionService = executionService;
        this.queryService = queryService;
    }

    @PostMapping("/runs")
    @PreAuthorize("hasAuthority('RESEARCH_EXECUTE')")
    public ResponseEntity<ApiResponse<BacktestRunResponse>> createRun(
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        @Valid @RequestBody CreateBacktestRunRequest request,
        HttpServletRequest httpRequest
    ) {
        String corr = httpRequest.getHeader("X-Correlation-Id");
        BacktestRunResponse created = executionService.createAndMaybeExecuteRun(
            request,
            principal != null ? principal.userId() : null,
            httpRequest.getRemoteAddr(),
            corr
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(created, corr));
    }

    @GetMapping("/runs")
    @PreAuthorize("hasAuthority('RESEARCH_READ')")
    public ResponseEntity<ApiResponse<PagedData<BacktestRunResponse>>> listRuns(
        @RequestParam(required = false) UUID strategyVersionUuid,
        @RequestParam(required = false) BacktestStatus status,
        @RequestParam(defaultValue = "0") @Min(0) int page,
        @RequestParam(defaultValue = "25") @Min(1) @Max(200) int size,
        HttpServletRequest httpRequest
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            queryService.listRuns(strategyVersionUuid, status, page, size),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @GetMapping("/runs/compare")
    @PreAuthorize("hasAuthority('RESEARCH_READ')")
    public ResponseEntity<ApiResponse<BacktestVersionComparisonResponse>> compareRuns(
        @RequestParam List<UUID> runIds,
        HttpServletRequest httpRequest
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            queryService.compareRuns(runIds),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @GetMapping("/runs/{runId}")
    @PreAuthorize("hasAuthority('RESEARCH_READ')")
    public ResponseEntity<ApiResponse<BacktestRunResponse>> getRun(
        @PathVariable UUID runId,
        HttpServletRequest httpRequest
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            queryService.getRun(runId),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @GetMapping("/runs/{runId}/metrics")
    @PreAuthorize("hasAuthority('RESEARCH_READ')")
    public ResponseEntity<ApiResponse<BacktestMetricsResponse>> getMetrics(
        @PathVariable UUID runId,
        HttpServletRequest httpRequest
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            queryService.getMetrics(runId),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @GetMapping("/runs/{runId}/trades")
    @PreAuthorize("hasAuthority('RESEARCH_READ')")
    public ResponseEntity<ApiResponse<PagedData<BacktestTradeResponse>>> getTrades(
        @PathVariable UUID runId,
        @RequestParam(defaultValue = "0") @Min(0) int page,
        @RequestParam(defaultValue = "200") @Min(1) @Max(1000) int size,
        HttpServletRequest httpRequest
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            queryService.getTrades(runId, page, size),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @GetMapping("/runs/{runId}/equity-curve")
    @PreAuthorize("hasAuthority('RESEARCH_READ')")
    public ResponseEntity<ApiResponse<PagedData<BacktestEquityPointResponse>>> getEquityCurve(
        @PathVariable UUID runId,
        @RequestParam(defaultValue = "0") @Min(0) int page,
        @RequestParam(defaultValue = "500") @Min(1) @Max(1000) int size,
        HttpServletRequest httpRequest
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            queryService.getEquityCurve(runId, page, size),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @GetMapping("/runs/{runId}/risk-events")
    @PreAuthorize("hasAuthority('RESEARCH_READ')")
    public ResponseEntity<ApiResponse<PagedData<BacktestRiskEventResponse>>> getRiskEvents(
        @PathVariable UUID runId,
        @RequestParam(defaultValue = "0") @Min(0) int page,
        @RequestParam(defaultValue = "200") @Min(1) @Max(1000) int size,
        HttpServletRequest httpRequest
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            queryService.getRiskEvents(runId, page, size),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @PostMapping("/runs/{runId}/execute")
    @PreAuthorize("hasAuthority('RESEARCH_EXECUTE')")
    public ResponseEntity<ApiResponse<BacktestRunResponse>> executeRun(
        @PathVariable UUID runId,
        HttpServletRequest httpRequest
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            executionService.executeRun(runId),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @PostMapping("/runs/{runId}/cancel")
    @PreAuthorize("hasAuthority('RESEARCH_EXECUTE')")
    public ResponseEntity<ApiResponse<BacktestRunResponse>> cancelRun(
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        @PathVariable UUID runId,
        HttpServletRequest httpRequest
    ) {
        String corr = httpRequest.getHeader("X-Correlation-Id");
        return ResponseEntity.ok(ApiResponse.ok(
            executionService.cancelRun(
                runId,
                principal != null ? principal.userId() : null,
                httpRequest.getRemoteAddr(),
                corr
            ),
            corr
        ));
    }

    @PostMapping("/walk-forward")
    @PreAuthorize("hasAuthority('RESEARCH_EXECUTE')")
    public ResponseEntity<ApiResponse<WalkForwardRunResponse>> createWalkForward(
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        @Valid @RequestBody CreateWalkForwardRequest request,
        HttpServletRequest httpRequest
    ) {
        String corr = httpRequest.getHeader("X-Correlation-Id");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(
            executionService.executeWalkForward(
                request,
                principal != null ? principal.userId() : null,
                httpRequest.getRemoteAddr(),
                corr
            ),
            corr
        ));
    }

    @GetMapping("/walk-forward")
    @PreAuthorize("hasAuthority('RESEARCH_READ')")
    public ResponseEntity<ApiResponse<PagedData<WalkForwardRunResponse>>> listWalkForwardRuns(
        @RequestParam UUID strategyVersionUuid,
        @RequestParam(defaultValue = "0") @Min(0) int page,
        @RequestParam(defaultValue = "25") @Min(1) @Max(200) int size,
        HttpServletRequest httpRequest
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            queryService.listWalkForwardRuns(strategyVersionUuid, page, size),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @GetMapping("/walk-forward/{walkForwardUuid}")
    @PreAuthorize("hasAuthority('RESEARCH_READ')")
    public ResponseEntity<ApiResponse<WalkForwardRunResponse>> getWalkForwardRun(
        @PathVariable UUID walkForwardUuid,
        HttpServletRequest httpRequest
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            queryService.getWalkForwardRun(walkForwardUuid),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }
}
