package com.algoforge.web.research;

import com.algoforge.common.api.ApiResponse;
import com.algoforge.common.api.PagedData;
import com.algoforge.common.mapping.MappingSupport;
import com.algoforge.common.validation.ValidUuid;
import com.algoforge.enums.AsyncJobStatus;
import com.algoforge.service.identity.AuthenticatedUserPrincipal;
import com.algoforge.service.identity.RbacConstants;
import com.algoforge.service.research.ResearchConfigurationService;
import com.algoforge.service.research.ResearchExperimentService;
import com.algoforge.service.research.ResearchWorkspaceService;
import com.algoforge.service.research.dto.ResearchDtos.CancelResearchExperimentRequest;
import com.algoforge.service.research.dto.ResearchDtos.ConfigureStrategyIndicatorRequest;
import com.algoforge.service.research.dto.ResearchDtos.ConfigureStrategyTimeframeRequest;
import com.algoforge.service.research.dto.ResearchDtos.CreateResearchExperimentRequest;
import com.algoforge.service.research.dto.ResearchDtos.CreateStandaloneWorkspaceRequest;
import com.algoforge.service.research.dto.ResearchDtos.ResearchExperimentResponse;
import com.algoforge.service.research.dto.ResearchDtos.ResearchWorkspaceResponse;
import com.algoforge.service.research.dto.ResearchDtos.StrategyIndicatorResponse;
import com.algoforge.service.research.dto.ResearchDtos.StrategyTimeframeResponse;
import com.algoforge.service.research.dto.ResearchDtos.UpdateResearchExperimentRequest;
import com.algoforge.service.research.dto.ResearchDtos.UpdateWorkspaceSettingsRequest;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Thin REST controller for Domain D research workspaces, experiments, and indicator configuration. */
@Validated
@RestController
@RequestMapping("/api/v1/research")
public class ResearchController {

    private static final int MAX_PAGE_SIZE = 100;

    private final ResearchWorkspaceService workspaceService;
    private final ResearchExperimentService experimentService;
    private final ResearchConfigurationService configurationService;

    public ResearchController(
        ResearchWorkspaceService workspaceService,
        ResearchExperimentService experimentService,
        ResearchConfigurationService configurationService
    ) {
        this.workspaceService = workspaceService;
        this.experimentService = experimentService;
        this.configurationService = configurationService;
    }

    @GetMapping("/workspaces/me")
    @PreAuthorize("hasAuthority('RESEARCH_READ')")
    public ResponseEntity<ApiResponse<ResearchWorkspaceResponse>> myWorkspace(
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            workspaceService.getMyWorkspace(principal.userId()),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @GetMapping("/workspaces")
    @PreAuthorize("hasAuthority('RESEARCH_READ')")
    public ResponseEntity<ApiResponse<PagedData<ResearchWorkspaceResponse>>> listWorkspaces(
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size,
        HttpServletRequest httpRequest
    ) {
        PagedData<ResearchWorkspaceResponse> result = workspaceService.listAccessibleWorkspaces(
            principal.userId(),
            hasAuditRead(principal),
            boundedPageable(page, size)
        );
        return ResponseEntity.ok(ApiResponse.ok(result, httpRequest.getHeader("X-Correlation-Id")));
    }

    @GetMapping("/workspaces/{workspaceUuid}")
    @PreAuthorize("hasAuthority('RESEARCH_READ')")
    public ResponseEntity<ApiResponse<ResearchWorkspaceResponse>> getWorkspace(
        @PathVariable @ValidUuid String workspaceUuid,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        UUID uuid = MappingSupport.parseUuid(workspaceUuid, "workspaceUuid");
        return ResponseEntity.ok(ApiResponse.ok(
            workspaceService.getWorkspaceByUuid(uuid, principal.userId(), hasAuditRead(principal)),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @PutMapping("/workspaces/{workspaceUuid}/settings")
    @PreAuthorize("hasAuthority('RESEARCH_EXECUTE')")
    public ResponseEntity<ApiResponse<ResearchWorkspaceResponse>> updateWorkspaceSettings(
        @PathVariable @ValidUuid String workspaceUuid,
        @Valid @RequestBody UpdateWorkspaceSettingsRequest request,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        UUID uuid = MappingSupport.parseUuid(workspaceUuid, "workspaceUuid");
        String correlationId = httpRequest.getHeader("X-Correlation-Id");
        ResearchWorkspaceResponse updated = workspaceService.updateWorkspaceSettings(
            uuid,
            request,
            principal.userId(),
            resolveClientIp(httpRequest),
            correlationId
        );
        return ResponseEntity.ok(ApiResponse.ok(updated, correlationId));
    }

    @PostMapping("/workspaces")
    @PreAuthorize("hasAuthority('RESEARCH_EXECUTE')")
    public ResponseEntity<ApiResponse<ResearchWorkspaceResponse>> createStandaloneWorkspace(
        @Valid @RequestBody CreateStandaloneWorkspaceRequest request,
        HttpServletRequest httpRequest
    ) {
        ResearchWorkspaceResponse created = workspaceService.createStandaloneWorkspace(request);
        return ResponseEntity.status(HttpStatus.CREATED)
            .body(ApiResponse.ok(created, httpRequest.getHeader("X-Correlation-Id")));
    }

    @PostMapping("/workspaces/{workspaceUuid}/archive")
    @PreAuthorize("hasAuthority('RESEARCH_EXECUTE')")
    public ResponseEntity<ApiResponse<ResearchWorkspaceResponse>> archiveWorkspace(
        @PathVariable @ValidUuid String workspaceUuid,
        HttpServletRequest httpRequest
    ) {
        UUID uuid = MappingSupport.parseUuid(workspaceUuid, "workspaceUuid");
        return ResponseEntity.ok(ApiResponse.ok(
            workspaceService.archiveWorkspace(uuid),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @PostMapping("/experiments")
    @PreAuthorize("hasAuthority('RESEARCH_EXECUTE')")
    public ResponseEntity<ApiResponse<ResearchExperimentResponse>> createExperiment(
        @Valid @RequestBody CreateResearchExperimentRequest request,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        String correlationId = httpRequest.getHeader("X-Correlation-Id");
        ResearchExperimentResponse created = experimentService.createExperiment(
            request,
            principal.userId(),
            resolveClientIp(httpRequest),
            correlationId
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(created, correlationId));
    }

    @GetMapping("/experiments")
    @PreAuthorize("hasAuthority('RESEARCH_READ')")
    public ResponseEntity<ApiResponse<PagedData<ResearchExperimentResponse>>> listExperiments(
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        @RequestParam(required = false) @ValidUuid String strategyVersionUuid,
        @RequestParam(required = false) AsyncJobStatus status,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size,
        HttpServletRequest httpRequest
    ) {
        UUID svUuid = (strategyVersionUuid == null || strategyVersionUuid.isBlank())
            ? null
            : MappingSupport.parseUuid(strategyVersionUuid, "strategyVersionUuid");
        PagedData<ResearchExperimentResponse> result = experimentService.listExperiments(
            svUuid,
            status,
            principal.userId(),
            hasAuditRead(principal),
            boundedPageable(page, size)
        );
        return ResponseEntity.ok(ApiResponse.ok(result, httpRequest.getHeader("X-Correlation-Id")));
    }

    @GetMapping("/experiments/{experimentUuid}")
    @PreAuthorize("hasAuthority('RESEARCH_READ')")
    public ResponseEntity<ApiResponse<ResearchExperimentResponse>> getExperiment(
        @PathVariable @ValidUuid String experimentUuid,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        UUID uuid = MappingSupport.parseUuid(experimentUuid, "experimentUuid");
        return ResponseEntity.ok(ApiResponse.ok(
            experimentService.getExperiment(uuid, principal.userId(), hasAuditRead(principal)),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @PutMapping("/experiments/{experimentUuid}")
    @PreAuthorize("hasAuthority('RESEARCH_EXECUTE')")
    public ResponseEntity<ApiResponse<ResearchExperimentResponse>> updateExperiment(
        @PathVariable @ValidUuid String experimentUuid,
        @Valid @RequestBody UpdateResearchExperimentRequest request,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        UUID uuid = MappingSupport.parseUuid(experimentUuid, "experimentUuid");
        String correlationId = httpRequest.getHeader("X-Correlation-Id");
        ResearchExperimentResponse updated = experimentService.updateExperiment(
            uuid,
            request,
            principal.userId(),
            resolveClientIp(httpRequest),
            correlationId
        );
        return ResponseEntity.ok(ApiResponse.ok(updated, correlationId));
    }

    @PostMapping("/experiments/{experimentUuid}/cancel")
    @PreAuthorize("hasAuthority('RESEARCH_EXECUTE')")
    public ResponseEntity<ApiResponse<ResearchExperimentResponse>> cancelExperiment(
        @PathVariable @ValidUuid String experimentUuid,
        @Valid @RequestBody CancelResearchExperimentRequest request,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        UUID uuid = MappingSupport.parseUuid(experimentUuid, "experimentUuid");
        String correlationId = httpRequest.getHeader("X-Correlation-Id");
        ResearchExperimentResponse cancelled = experimentService.cancelExperiment(
            uuid,
            request.reason(),
            principal.userId(),
            resolveClientIp(httpRequest),
            correlationId
        );
        return ResponseEntity.ok(ApiResponse.ok(cancelled, correlationId));
    }

    @PostMapping("/experiments/{experimentUuid}/archive")
    @PreAuthorize("hasAuthority('RESEARCH_EXECUTE')")
    public ResponseEntity<ApiResponse<ResearchExperimentResponse>> archiveExperiment(
        @PathVariable @ValidUuid String experimentUuid,
        HttpServletRequest httpRequest
    ) {
        UUID uuid = MappingSupport.parseUuid(experimentUuid, "experimentUuid");
        return ResponseEntity.ok(ApiResponse.ok(
            experimentService.archiveExperiment(uuid),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @PostMapping("/strategies/{strategyUuid}/versions/{versionUuid}/timeframes")
    @PreAuthorize("hasAnyAuthority('RESEARCH_EXECUTE','STRATEGY_WRITE')")
    public ResponseEntity<ApiResponse<StrategyTimeframeResponse>> configureTimeframe(
        @PathVariable @ValidUuid String strategyUuid,
        @PathVariable @ValidUuid String versionUuid,
        @Valid @RequestBody ConfigureStrategyTimeframeRequest request,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        UUID sUuid = MappingSupport.parseUuid(strategyUuid, "strategyUuid");
        UUID vUuid = MappingSupport.parseUuid(versionUuid, "versionUuid");
        String correlationId = httpRequest.getHeader("X-Correlation-Id");
        StrategyTimeframeResponse created = configurationService.configureTimeframe(
            sUuid,
            vUuid,
            request,
            principal.userId(),
            resolveClientIp(httpRequest),
            correlationId
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(created, correlationId));
    }

    @GetMapping("/strategies/{strategyUuid}/versions/{versionUuid}/timeframes")
    @PreAuthorize("hasAuthority('RESEARCH_READ')")
    public ResponseEntity<ApiResponse<List<StrategyTimeframeResponse>>> listTimeframes(
        @PathVariable @ValidUuid String strategyUuid,
        @PathVariable @ValidUuid String versionUuid,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        UUID sUuid = MappingSupport.parseUuid(strategyUuid, "strategyUuid");
        UUID vUuid = MappingSupport.parseUuid(versionUuid, "versionUuid");
        return ResponseEntity.ok(ApiResponse.ok(
            configurationService.listTimeframes(sUuid, vUuid, principal.userId(), hasAuditRead(principal)),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @PostMapping("/strategies/{strategyUuid}/versions/{versionUuid}/indicators")
    @PreAuthorize("hasAnyAuthority('RESEARCH_EXECUTE','STRATEGY_WRITE')")
    public ResponseEntity<ApiResponse<StrategyIndicatorResponse>> configureIndicator(
        @PathVariable @ValidUuid String strategyUuid,
        @PathVariable @ValidUuid String versionUuid,
        @Valid @RequestBody ConfigureStrategyIndicatorRequest request,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        UUID sUuid = MappingSupport.parseUuid(strategyUuid, "strategyUuid");
        UUID vUuid = MappingSupport.parseUuid(versionUuid, "versionUuid");
        String correlationId = httpRequest.getHeader("X-Correlation-Id");
        StrategyIndicatorResponse created = configurationService.configureIndicator(
            sUuid,
            vUuid,
            request,
            principal.userId(),
            resolveClientIp(httpRequest),
            correlationId
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(created, correlationId));
    }

    @GetMapping("/strategies/{strategyUuid}/versions/{versionUuid}/indicators")
    @PreAuthorize("hasAuthority('RESEARCH_READ')")
    public ResponseEntity<ApiResponse<List<StrategyIndicatorResponse>>> listIndicators(
        @PathVariable @ValidUuid String strategyUuid,
        @PathVariable @ValidUuid String versionUuid,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        UUID sUuid = MappingSupport.parseUuid(strategyUuid, "strategyUuid");
        UUID vUuid = MappingSupport.parseUuid(versionUuid, "versionUuid");
        return ResponseEntity.ok(ApiResponse.ok(
            configurationService.listIndicators(sUuid, vUuid, principal.userId(), hasAuditRead(principal)),
            httpRequest.getHeader("X-Correlation-Id")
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
