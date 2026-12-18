package com.algoforge.web.marketdata;

import com.algoforge.common.api.ApiResponse;
import com.algoforge.common.api.PagedData;
import com.algoforge.enums.HistoricalDataJobStatus;
import com.algoforge.enums.MarketDataGapStatus;
import com.algoforge.service.identity.AuthenticatedUserPrincipal;
import com.algoforge.service.marketdata.dto.HistoricalMarketDataDtos.CreateHistoricalIngestionJobRequest;
import com.algoforge.service.marketdata.dto.HistoricalMarketDataDtos.HistoricalCandleResponse;
import com.algoforge.service.marketdata.dto.HistoricalMarketDataDtos.HistoricalCoverageSummaryResponse;
import com.algoforge.service.marketdata.dto.HistoricalMarketDataDtos.HistoricalIngestionJobResponse;
import com.algoforge.service.marketdata.dto.HistoricalMarketDataDtos.HistoricalJobProgressResponse;
import com.algoforge.service.marketdata.dto.HistoricalMarketDataDtos.MarketDataGapResponse;
import com.algoforge.service.marketdata.dto.HistoricalMarketDataDtos.RepairGapRequest;
import com.algoforge.service.marketdata.historical.HistoricalDataIngestionJobService;
import com.algoforge.service.marketdata.historical.HistoricalDataQueryService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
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
 * Authenticated RBAC-protected REST API for Phase 16.4.3.4 historical market-data backfill jobs,
 * progress inspection, persisted MySQL candle queries, missing-interval gap tracking, targeted gap
 * repair, and honest coverage summaries. Strictly read-only toward Delta Exchange India.
 */
@Validated
@RestController
@RequestMapping("/api/v1/market-data/historical")
public class HistoricalMarketDataController {

    private final HistoricalDataIngestionJobService jobService;
    private final HistoricalDataQueryService queryService;

    public HistoricalMarketDataController(
        HistoricalDataIngestionJobService jobService,
        HistoricalDataQueryService queryService
    ) {
        this.jobService = jobService;
        this.queryService = queryService;
    }

    @PostMapping("/jobs")
    @PreAuthorize("hasAuthority('MARKET_DATA_MANAGE')")
    public ResponseEntity<ApiResponse<HistoricalIngestionJobResponse>> createJob(
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        @Valid @RequestBody CreateHistoricalIngestionJobRequest request,
        HttpServletRequest httpRequest
    ) {
        HistoricalIngestionJobResponse created = jobService.createJob(
            request,
            principal != null ? principal.userId() : null
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(
            created,
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @GetMapping("/jobs")
    @PreAuthorize("hasAuthority('MARKET_DATA_READ')")
    public ResponseEntity<ApiResponse<PagedData<HistoricalIngestionJobResponse>>> listJobs(
        @RequestParam(required = false) @Size(max = 16) @Pattern(regexp = "^[A-Za-z0-9_-]{1,16}$") String symbol,
        @RequestParam(required = false) @Size(max = 8) String timeframe,
        @RequestParam(required = false) HistoricalDataJobStatus status,
        @RequestParam(defaultValue = "0") @Min(0) int page,
        @RequestParam(defaultValue = "25") @Min(1) @Max(200) int size,
        HttpServletRequest httpRequest
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            queryService.listJobs(symbol, timeframe, status, page, size),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @GetMapping("/jobs/{jobUuid}")
    @PreAuthorize("hasAuthority('MARKET_DATA_READ')")
    public ResponseEntity<ApiResponse<HistoricalIngestionJobResponse>> getJob(
        @PathVariable UUID jobUuid,
        HttpServletRequest httpRequest
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            queryService.getJob(jobUuid),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @GetMapping("/jobs/{jobUuid}/progress")
    @PreAuthorize("hasAuthority('MARKET_DATA_READ')")
    public ResponseEntity<ApiResponse<HistoricalJobProgressResponse>> getJobProgress(
        @PathVariable UUID jobUuid,
        HttpServletRequest httpRequest
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            queryService.getJobProgress(jobUuid),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @PostMapping("/jobs/{jobUuid}/execute")
    @PreAuthorize("hasAuthority('MARKET_DATA_MANAGE')")
    public ResponseEntity<ApiResponse<HistoricalIngestionJobResponse>> executeJob(
        @PathVariable UUID jobUuid,
        HttpServletRequest httpRequest
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            jobService.executeJob(jobUuid),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @PostMapping("/jobs/{jobUuid}/pause")
    @PreAuthorize("hasAuthority('MARKET_DATA_MANAGE')")
    public ResponseEntity<ApiResponse<HistoricalIngestionJobResponse>> pauseJob(
        @PathVariable UUID jobUuid,
        HttpServletRequest httpRequest
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            jobService.pauseJob(jobUuid),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @PostMapping("/jobs/{jobUuid}/resume")
    @PreAuthorize("hasAuthority('MARKET_DATA_MANAGE')")
    public ResponseEntity<ApiResponse<HistoricalIngestionJobResponse>> resumeJob(
        @PathVariable UUID jobUuid,
        @RequestParam(defaultValue = "false") boolean autoExecute,
        HttpServletRequest httpRequest
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            jobService.resumeJob(jobUuid, autoExecute),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @PostMapping("/jobs/{jobUuid}/cancel")
    @PreAuthorize("hasAuthority('MARKET_DATA_MANAGE')")
    public ResponseEntity<ApiResponse<HistoricalIngestionJobResponse>> cancelJob(
        @PathVariable UUID jobUuid,
        HttpServletRequest httpRequest
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            jobService.cancelJob(jobUuid),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @GetMapping("/candles")
    @PreAuthorize("hasAuthority('MARKET_DATA_READ')")
    public ResponseEntity<ApiResponse<PagedData<HistoricalCandleResponse>>> getStoredCandles(
        @RequestParam @NotBlank @Size(max = 16) @Pattern(regexp = "^[A-Za-z0-9_-]{1,16}$") String symbol,
        @RequestParam @NotBlank @Size(max = 8) String timeframe,
        @RequestParam(required = false) Instant fromUtc,
        @RequestParam(required = false) Instant toUtc,
        @RequestParam(defaultValue = "true") boolean closedOnly,
        @RequestParam(defaultValue = "0") @Min(0) int page,
        @RequestParam(defaultValue = "500") @Min(1) @Max(2000) int size,
        HttpServletRequest httpRequest
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            queryService.queryStoredCandles(symbol, timeframe, fromUtc, toUtc, closedOnly, page, size),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @GetMapping("/coverage")
    @PreAuthorize("hasAuthority('MARKET_DATA_READ')")
    public ResponseEntity<ApiResponse<HistoricalCoverageSummaryResponse>> getCoverage(
        @RequestParam @NotBlank @Size(max = 16) @Pattern(regexp = "^[A-Za-z0-9_-]{1,16}$") String symbol,
        @RequestParam @NotBlank @Size(max = 8) String timeframe,
        @RequestParam @NotNull Instant fromUtc,
        @RequestParam @NotNull Instant toUtc,
        HttpServletRequest httpRequest
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            queryService.getCoverageSummary(symbol, timeframe, fromUtc, toUtc),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @GetMapping("/gaps")
    @PreAuthorize("hasAuthority('MARKET_DATA_READ')")
    public ResponseEntity<ApiResponse<PagedData<MarketDataGapResponse>>> listGaps(
        @RequestParam(required = false) @Size(max = 16) @Pattern(regexp = "^[A-Za-z0-9_-]{1,16}$") String symbol,
        @RequestParam(required = false) @Size(max = 8) String timeframe,
        @RequestParam(required = false) MarketDataGapStatus status,
        @RequestParam(required = false) Instant fromUtc,
        @RequestParam(required = false) Instant toUtc,
        @RequestParam(defaultValue = "0") @Min(0) int page,
        @RequestParam(defaultValue = "50") @Min(1) @Max(500) int size,
        HttpServletRequest httpRequest
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            queryService.listGaps(symbol, timeframe, status, fromUtc, toUtc, page, size),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @PostMapping("/gaps/{gapUuid}/repair")
    @PreAuthorize("hasAuthority('MARKET_DATA_MANAGE')")
    public ResponseEntity<ApiResponse<HistoricalIngestionJobResponse>> repairGap(
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        @PathVariable UUID gapUuid,
        @RequestBody(required = false) RepairGapRequest request,
        HttpServletRequest httpRequest
    ) {
        boolean autoExecute = request != null && Boolean.TRUE.equals(request.autoExecute());
        HistoricalIngestionJobResponse repairJob = jobService.repairGap(
            gapUuid,
            principal != null ? principal.userId() : null,
            autoExecute
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(
            repairJob,
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }
}
