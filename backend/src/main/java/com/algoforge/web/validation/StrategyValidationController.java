package com.algoforge.web.validation;

import com.algoforge.common.api.ApiResponse;
import com.algoforge.common.api.PagedData;
import com.algoforge.enums.QualificationStatus;
import com.algoforge.service.identity.AuthenticatedUserPrincipal;
import com.algoforge.service.validation.StrategyQualificationService;
import com.algoforge.service.validation.dto.StrategyValidationDtos.CreateQualificationRunRequest;
import com.algoforge.service.validation.dto.StrategyValidationDtos.QualificationGateResponse;
import com.algoforge.service.validation.dto.StrategyValidationDtos.QualificationRunResponse;
import com.algoforge.service.validation.dto.StrategyValidationDtos.ReviewQualificationRequest;
import com.algoforge.service.validation.dto.StrategyValidationDtos.StrategyQualificationStatusResponse;
import com.algoforge.service.validation.dto.StrategyValidationDtos.SuspendQualificationRequest;
import com.algoforge.service.validation.dto.StrategyValidationDtos.ValidationEvidenceResponse;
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
 * Secured REST API for Phase 16.4.3.7 Strategy Validation &amp; Qualification Engine.
 */
@Validated
@RestController
@RequestMapping("/api/v1/strategy-validation")
public class StrategyValidationController {

    private final StrategyQualificationService qualificationService;

    public StrategyValidationController(StrategyQualificationService qualificationService) {
        this.qualificationService = qualificationService;
    }

    @PostMapping("/runs")
    @PreAuthorize("hasAuthority('RESEARCH_EXECUTE')")
    public ResponseEntity<ApiResponse<QualificationRunResponse>> createRun(
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        @Valid @RequestBody CreateQualificationRunRequest request,
        HttpServletRequest httpRequest
    ) {
        String corr = httpRequest.getHeader("X-Correlation-Id");
        QualificationRunResponse created = qualificationService.createAndEvaluateRun(
            request,
            principal != null ? principal.userId() : null,
            httpRequest.getRemoteAddr(),
            corr
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(created, corr));
    }

    @GetMapping("/runs")
    @PreAuthorize("hasAuthority('RESEARCH_READ')")
    public ResponseEntity<ApiResponse<PagedData<QualificationRunResponse>>> listRuns(
        @RequestParam(required = false) UUID strategyVersionUuid,
        @RequestParam(required = false) QualificationStatus status,
        @RequestParam(defaultValue = "0") @Min(0) int page,
        @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size,
        HttpServletRequest httpRequest
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            qualificationService.listRuns(strategyVersionUuid, status, page, size),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @GetMapping("/runs/{runId}")
    @PreAuthorize("hasAuthority('RESEARCH_READ')")
    public ResponseEntity<ApiResponse<QualificationRunResponse>> getRun(
        @PathVariable UUID runId,
        HttpServletRequest httpRequest
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            qualificationService.getRun(runId),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @GetMapping("/runs/{runId}/gates")
    @PreAuthorize("hasAuthority('RESEARCH_READ')")
    public ResponseEntity<ApiResponse<List<QualificationGateResponse>>> getGates(
        @PathVariable UUID runId,
        HttpServletRequest httpRequest
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            qualificationService.getGates(runId),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @GetMapping("/runs/{runId}/evidence")
    @PreAuthorize("hasAuthority('RESEARCH_READ')")
    public ResponseEntity<ApiResponse<PagedData<ValidationEvidenceResponse>>> getEvidence(
        @PathVariable UUID runId,
        @RequestParam(defaultValue = "0") @Min(0) int page,
        @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size,
        HttpServletRequest httpRequest
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            qualificationService.getEvidence(runId, page, size),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @GetMapping("/strategies/{strategyId}/status")
    @PreAuthorize("hasAuthority('RESEARCH_READ')")
    public ResponseEntity<ApiResponse<StrategyQualificationStatusResponse>> getStrategyStatus(
        @PathVariable UUID strategyId,
        HttpServletRequest httpRequest
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            qualificationService.getStrategyStatus(strategyId),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @PostMapping("/runs/{runId}/review")
    @PreAuthorize("hasAuthority('STRATEGY_VALIDATION_REVIEW')")
    public ResponseEntity<ApiResponse<QualificationRunResponse>> reviewRun(
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        @PathVariable UUID runId,
        @Valid @RequestBody ReviewQualificationRequest request,
        HttpServletRequest httpRequest
    ) {
        String corr = httpRequest.getHeader("X-Correlation-Id");
        return ResponseEntity.ok(ApiResponse.ok(
            qualificationService.reviewRun(
                runId,
                request,
                principal != null ? principal.userId() : null,
                httpRequest.getRemoteAddr(),
                corr
            ),
            corr
        ));
    }

    @PostMapping("/runs/{runId}/suspend")
    @PreAuthorize("hasAnyAuthority('STRATEGY_VALIDATION_REVIEW','KILL_SWITCH_TRIGGER')")
    public ResponseEntity<ApiResponse<QualificationRunResponse>> suspendRun(
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        @PathVariable UUID runId,
        @Valid @RequestBody SuspendQualificationRequest request,
        HttpServletRequest httpRequest
    ) {
        String corr = httpRequest.getHeader("X-Correlation-Id");
        return ResponseEntity.ok(ApiResponse.ok(
            qualificationService.suspendRun(
                runId,
                request,
                principal != null ? principal.userId() : null,
                httpRequest.getRemoteAddr(),
                corr
            ),
            corr
        ));
    }
}
