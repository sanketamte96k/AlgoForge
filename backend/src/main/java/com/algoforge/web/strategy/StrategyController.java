package com.algoforge.web.strategy;

import com.algoforge.common.api.ApiResponse;
import com.algoforge.common.api.PagedData;
import com.algoforge.common.mapping.MappingSupport;
import com.algoforge.common.validation.ValidUuid;
import com.algoforge.enums.StrategyCategory;
import com.algoforge.enums.StrategyLifecycleState;
import com.algoforge.enums.StrategyOrigin;
import com.algoforge.enums.StrategyVerificationStatus;
import com.algoforge.service.identity.AuthenticatedUserPrincipal;
import com.algoforge.service.identity.RbacConstants;
import com.algoforge.service.strategy.StrategyLifecycleService;
import com.algoforge.service.strategy.StrategyService;
import com.algoforge.service.strategy.StrategyVersionService;
import com.algoforge.service.strategy.dto.StrategyDtos.ApproveLiveStrategyRequest;
import com.algoforge.service.strategy.dto.StrategyDtos.ArchiveStrategyRequest;
import com.algoforge.service.strategy.dto.StrategyDtos.CreateStrategyRequest;
import com.algoforge.service.strategy.dto.StrategyDtos.CreateStrategyVersionRequest;
import com.algoforge.service.strategy.dto.StrategyDtos.LifecycleTransitionRuleResponse;
import com.algoforge.service.strategy.dto.StrategyDtos.NativeStrategyIdentityResponse;
import com.algoforge.service.strategy.dto.StrategyDtos.StrategyLifecycleEventResponse;
import com.algoforge.service.strategy.dto.StrategyDtos.StrategyParameterResponse;
import com.algoforge.service.strategy.dto.StrategyDtos.StrategyResponse;
import com.algoforge.service.strategy.dto.StrategyDtos.StrategyVersionResponse;
import com.algoforge.service.strategy.dto.StrategyDtos.TransitionLifecycleRequest;
import com.algoforge.service.strategy.dto.StrategyDtos.UpdateStrategyMetadataRequest;
import com.algoforge.service.strategy.dto.StrategyDtos.UpsertStrategyParametersRequest;
import com.algoforge.service.strategy.dto.StrategyDtos.VersionHashVerificationResponse;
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

/** Thin REST controller for Domain C strategy CRUD, immutable versioning, parameters, and lifecycle. */
@Validated
@RestController
@RequestMapping("/api/v1/strategies")
public class StrategyController {

    private static final int MAX_PAGE_SIZE = 100;

    private final StrategyService strategyService;
    private final StrategyVersionService strategyVersionService;
    private final StrategyLifecycleService strategyLifecycleService;

    public StrategyController(
        StrategyService strategyService,
        StrategyVersionService strategyVersionService,
        StrategyLifecycleService strategyLifecycleService
    ) {
        this.strategyService = strategyService;
        this.strategyVersionService = strategyVersionService;
        this.strategyLifecycleService = strategyLifecycleService;
    }

    @PostMapping
    @PreAuthorize("hasAuthority('STRATEGY_WRITE')")
    public ResponseEntity<ApiResponse<StrategyResponse>> createStrategy(
        @Valid @RequestBody CreateStrategyRequest request,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        String correlationId = httpRequest.getHeader("X-Correlation-Id");
        StrategyResponse created = strategyService.createStrategy(
            request,
            principal.userId(),
            resolveClientIp(httpRequest),
            correlationId
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(created, correlationId));
    }

    @GetMapping
    @PreAuthorize("hasAuthority('STRATEGY_READ')")
    public ResponseEntity<ApiResponse<PagedData<StrategyResponse>>> listStrategies(
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size,
        @RequestParam(defaultValue = "false") boolean includeArchived,
        @RequestParam(required = false) StrategyOrigin origin,
        @RequestParam(required = false) StrategyCategory category,
        @RequestParam(required = false) StrategyVerificationStatus verificationStatus,
        @RequestParam(required = false) StrategyLifecycleState lifecycleState,
        @RequestParam(required = false) String search,
        HttpServletRequest httpRequest
    ) {
        PagedData<StrategyResponse> result = strategyService.listStrategiesFiltered(
            principal.userId(),
            hasAuditRead(principal),
            includeArchived,
            origin,
            category,
            verificationStatus,
            lifecycleState,
            search,
            boundedPageable(page, size)
        );
        return ResponseEntity.ok(ApiResponse.ok(result, httpRequest.getHeader("X-Correlation-Id")));
    }

    @GetMapping("/native-identities")
    @PreAuthorize("hasAuthority('STRATEGY_READ')")
    public ResponseEntity<ApiResponse<List<NativeStrategyIdentityResponse>>> listNativeIdentities(
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            strategyService.listNativeIdentities(principal.userId()),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @PostMapping("/native-identities/bootstrap")
    @PreAuthorize("hasAuthority('STRATEGY_WRITE')")
    public ResponseEntity<ApiResponse<List<StrategyResponse>>> bootstrapNativeIdentities(
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        String correlationId = httpRequest.getHeader("X-Correlation-Id");
        return ResponseEntity.ok(ApiResponse.ok(
            strategyService.bootstrapNativeIdentities(principal.userId(), resolveClientIp(httpRequest), correlationId),
            correlationId
        ));
    }

    @GetMapping("/lifecycle/transitions")
    @PreAuthorize("hasAuthority('STRATEGY_READ')")
    public ResponseEntity<ApiResponse<List<LifecycleTransitionRuleResponse>>> listLifecycleTransitionRules(
        HttpServletRequest httpRequest
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            strategyLifecycleService.listTransitionRules(),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @GetMapping("/{strategyUuid}")
    @PreAuthorize("hasAuthority('STRATEGY_READ')")
    public ResponseEntity<ApiResponse<StrategyResponse>> getStrategy(
        @PathVariable @ValidUuid String strategyUuid,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        UUID uuid = MappingSupport.parseUuid(strategyUuid, "strategyUuid");
        StrategyResponse strategy = strategyService.getStrategy(uuid, principal.userId(), hasAuditRead(principal));
        return ResponseEntity.ok(ApiResponse.ok(strategy, httpRequest.getHeader("X-Correlation-Id")));
    }

    @PutMapping("/{strategyUuid}")
    @PreAuthorize("hasAuthority('STRATEGY_WRITE')")
    public ResponseEntity<ApiResponse<StrategyResponse>> updateMetadata(
        @PathVariable @ValidUuid String strategyUuid,
        @Valid @RequestBody UpdateStrategyMetadataRequest request,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        UUID uuid = MappingSupport.parseUuid(strategyUuid, "strategyUuid");
        String correlationId = httpRequest.getHeader("X-Correlation-Id");
        StrategyResponse updated = strategyService.updateStrategyMetadata(
            uuid,
            request,
            principal.userId(),
            resolveClientIp(httpRequest),
            correlationId
        );
        return ResponseEntity.ok(ApiResponse.ok(updated, correlationId));
    }

    @PostMapping("/{strategyUuid}/archive")
    @PreAuthorize("hasAuthority('STRATEGY_WRITE')")
    public ResponseEntity<ApiResponse<StrategyResponse>> archiveStrategy(
        @PathVariable @ValidUuid String strategyUuid,
        @Valid @RequestBody ArchiveStrategyRequest request,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        UUID uuid = MappingSupport.parseUuid(strategyUuid, "strategyUuid");
        String correlationId = httpRequest.getHeader("X-Correlation-Id");
        StrategyResponse archived = strategyService.archiveStrategy(
            uuid,
            request.reason(),
            principal.userId(),
            resolveClientIp(httpRequest),
            correlationId
        );
        return ResponseEntity.ok(ApiResponse.ok(archived, correlationId));
    }

    @PostMapping("/{strategyUuid}/versions")
    @PreAuthorize("hasAuthority('STRATEGY_WRITE')")
    public ResponseEntity<ApiResponse<StrategyVersionResponse>> createVersion(
        @PathVariable @ValidUuid String strategyUuid,
        @Valid @RequestBody CreateStrategyVersionRequest request,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        UUID sUuid = MappingSupport.parseUuid(strategyUuid, "strategyUuid");
        String correlationId = httpRequest.getHeader("X-Correlation-Id");
        StrategyVersionResponse created = strategyVersionService.createVersion(
            sUuid,
            request,
            principal.userId(),
            resolveClientIp(httpRequest),
            correlationId
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(created, correlationId));
    }

    @GetMapping("/{strategyUuid}/versions")
    @PreAuthorize("hasAuthority('STRATEGY_READ')")
    public ResponseEntity<ApiResponse<PagedData<StrategyVersionResponse>>> listVersions(
        @PathVariable @ValidUuid String strategyUuid,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        @RequestParam(required = false) StrategyLifecycleState state,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size,
        HttpServletRequest httpRequest
    ) {
        UUID sUuid = MappingSupport.parseUuid(strategyUuid, "strategyUuid");
        PagedData<StrategyVersionResponse> result = strategyVersionService.listVersions(
            sUuid,
            state,
            principal.userId(),
            hasAuditRead(principal),
            boundedPageable(page, size)
        );
        return ResponseEntity.ok(ApiResponse.ok(result, httpRequest.getHeader("X-Correlation-Id")));
    }

    @GetMapping("/{strategyUuid}/versions/{versionUuid}")
    @PreAuthorize("hasAuthority('STRATEGY_READ')")
    public ResponseEntity<ApiResponse<StrategyVersionResponse>> getVersion(
        @PathVariable @ValidUuid String strategyUuid,
        @PathVariable @ValidUuid String versionUuid,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        UUID sUuid = MappingSupport.parseUuid(strategyUuid, "strategyUuid");
        UUID vUuid = MappingSupport.parseUuid(versionUuid, "versionUuid");
        StrategyVersionResponse version = strategyVersionService.getVersion(
            sUuid,
            vUuid,
            principal.userId(),
            hasAuditRead(principal)
        );
        return ResponseEntity.ok(ApiResponse.ok(version, httpRequest.getHeader("X-Correlation-Id")));
    }

    @PostMapping("/{strategyUuid}/versions/{versionUuid}/lock")
    @PreAuthorize("hasAuthority('STRATEGY_WRITE')")
    public ResponseEntity<ApiResponse<StrategyVersionResponse>> lockVersion(
        @PathVariable @ValidUuid String strategyUuid,
        @PathVariable @ValidUuid String versionUuid,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        UUID sUuid = MappingSupport.parseUuid(strategyUuid, "strategyUuid");
        UUID vUuid = MappingSupport.parseUuid(versionUuid, "versionUuid");
        String correlationId = httpRequest.getHeader("X-Correlation-Id");
        StrategyVersionResponse locked = strategyVersionService.lockVersion(
            sUuid,
            vUuid,
            principal.userId(),
            resolveClientIp(httpRequest),
            correlationId
        );
        return ResponseEntity.ok(ApiResponse.ok(locked, correlationId));
    }

    @PostMapping("/{strategyUuid}/versions/{versionUuid}/verify-hash")
    @PreAuthorize("hasAuthority('STRATEGY_READ')")
    public ResponseEntity<ApiResponse<VersionHashVerificationResponse>> verifyVersionHash(
        @PathVariable @ValidUuid String strategyUuid,
        @PathVariable @ValidUuid String versionUuid,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        UUID sUuid = MappingSupport.parseUuid(strategyUuid, "strategyUuid");
        UUID vUuid = MappingSupport.parseUuid(versionUuid, "versionUuid");
        String correlationId = httpRequest.getHeader("X-Correlation-Id");
        VersionHashVerificationResponse verification = strategyVersionService.verifyVersionHash(
            sUuid,
            vUuid,
            principal.userId(),
            hasAuditRead(principal),
            resolveClientIp(httpRequest),
            correlationId
        );
        return ResponseEntity.ok(ApiResponse.ok(verification, correlationId));
    }

    @GetMapping("/{strategyUuid}/versions/{versionUuid}/parameters")
    @PreAuthorize("hasAuthority('STRATEGY_READ')")
    public ResponseEntity<ApiResponse<List<StrategyParameterResponse>>> listParameters(
        @PathVariable @ValidUuid String strategyUuid,
        @PathVariable @ValidUuid String versionUuid,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        UUID sUuid = MappingSupport.parseUuid(strategyUuid, "strategyUuid");
        UUID vUuid = MappingSupport.parseUuid(versionUuid, "versionUuid");
        List<StrategyParameterResponse> params = strategyVersionService.listParameters(
            sUuid,
            vUuid,
            principal.userId(),
            hasAuditRead(principal)
        );
        return ResponseEntity.ok(ApiResponse.ok(params, httpRequest.getHeader("X-Correlation-Id")));
    }

    @PutMapping("/{strategyUuid}/versions/{versionUuid}/parameters")
    @PreAuthorize("hasAuthority('STRATEGY_WRITE')")
    public ResponseEntity<ApiResponse<StrategyVersionResponse>> replaceDraftParameters(
        @PathVariable @ValidUuid String strategyUuid,
        @PathVariable @ValidUuid String versionUuid,
        @Valid @RequestBody UpsertStrategyParametersRequest request,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        UUID sUuid = MappingSupport.parseUuid(strategyUuid, "strategyUuid");
        UUID vUuid = MappingSupport.parseUuid(versionUuid, "versionUuid");
        String correlationId = httpRequest.getHeader("X-Correlation-Id");
        StrategyVersionResponse updated = strategyVersionService.replaceDraftParameters(
            sUuid,
            vUuid,
            request,
            principal.userId(),
            resolveClientIp(httpRequest),
            correlationId
        );
        return ResponseEntity.ok(ApiResponse.ok(updated, correlationId));
    }

    @PostMapping("/{strategyUuid}/versions/{versionUuid}/lifecycle")
    @PreAuthorize("hasAnyAuthority('STRATEGY_WRITE','RESEARCH_EXECUTE','STRATEGY_DEPLOY_PAPER','LIVE_APPROVE','KILL_SWITCH_TRIGGER','LIVE_EXECUTION_CONTROL')")
    public ResponseEntity<ApiResponse<StrategyVersionResponse>> transitionLifecycle(
        @PathVariable @ValidUuid String strategyUuid,
        @PathVariable @ValidUuid String versionUuid,
        @Valid @RequestBody TransitionLifecycleRequest request,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        UUID sUuid = MappingSupport.parseUuid(strategyUuid, "strategyUuid");
        UUID vUuid = MappingSupport.parseUuid(versionUuid, "versionUuid");
        String correlationId = httpRequest.getHeader("X-Correlation-Id");
        StrategyVersionResponse updated = strategyLifecycleService.transitionLifecycle(
            sUuid,
            vUuid,
            request,
            principal.userId(),
            principal.authorities(),
            resolveClientIp(httpRequest),
            correlationId
        );
        return ResponseEntity.ok(ApiResponse.ok(updated, correlationId));
    }

    @PostMapping("/{strategyUuid}/versions/{versionUuid}/approve-live")
    @PreAuthorize("hasAuthority('LIVE_APPROVE')")
    public ResponseEntity<ApiResponse<StrategyVersionResponse>> approveForLive(
        @PathVariable @ValidUuid String strategyUuid,
        @PathVariable @ValidUuid String versionUuid,
        @Valid @RequestBody ApproveLiveStrategyRequest request,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        UUID sUuid = MappingSupport.parseUuid(strategyUuid, "strategyUuid");
        UUID vUuid = MappingSupport.parseUuid(versionUuid, "versionUuid");
        String correlationId = httpRequest.getHeader("X-Correlation-Id");
        StrategyVersionResponse approved = strategyLifecycleService.approveForLive(
            sUuid,
            vUuid,
            request,
            principal.userId(),
            principal.authorities(),
            resolveClientIp(httpRequest),
            correlationId
        );
        return ResponseEntity.ok(ApiResponse.ok(approved, correlationId));
    }

    @GetMapping("/{strategyUuid}/versions/{versionUuid}/lifecycle-events")
    @PreAuthorize("hasAuthority('STRATEGY_READ')")
    public ResponseEntity<ApiResponse<PagedData<StrategyLifecycleEventResponse>>> listVersionLifecycleEvents(
        @PathVariable @ValidUuid String strategyUuid,
        @PathVariable @ValidUuid String versionUuid,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size,
        HttpServletRequest httpRequest
    ) {
        UUID sUuid = MappingSupport.parseUuid(strategyUuid, "strategyUuid");
        UUID vUuid = MappingSupport.parseUuid(versionUuid, "versionUuid");
        PagedData<StrategyLifecycleEventResponse> events = strategyVersionService.listVersionLifecycleEvents(
            sUuid,
            vUuid,
            principal.userId(),
            hasAuditRead(principal),
            boundedPageable(page, size)
        );
        return ResponseEntity.ok(ApiResponse.ok(events, httpRequest.getHeader("X-Correlation-Id")));
    }

    @GetMapping("/{strategyUuid}/lifecycle-events")
    @PreAuthorize("hasAuthority('STRATEGY_READ')")
    public ResponseEntity<ApiResponse<PagedData<StrategyLifecycleEventResponse>>> listStrategyLifecycleEvents(
        @PathVariable @ValidUuid String strategyUuid,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size,
        HttpServletRequest httpRequest
    ) {
        UUID sUuid = MappingSupport.parseUuid(strategyUuid, "strategyUuid");
        PagedData<StrategyLifecycleEventResponse> events = strategyVersionService.listStrategyLifecycleEvents(
            sUuid,
            principal.userId(),
            hasAuditRead(principal),
            boundedPageable(page, size)
        );
        return ResponseEntity.ok(ApiResponse.ok(events, httpRequest.getHeader("X-Correlation-Id")));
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
