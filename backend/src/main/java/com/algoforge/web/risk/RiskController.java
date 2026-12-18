package com.algoforge.web.risk;

import com.algoforge.common.api.ApiResponse;
import com.algoforge.common.api.PagedData;
import com.algoforge.common.mapping.MappingSupport;
import com.algoforge.common.validation.ValidUuid;
import com.algoforge.enums.TradingMode;
import com.algoforge.service.identity.AuthenticatedUserPrincipal;
import com.algoforge.service.identity.RbacConstants;
import com.algoforge.service.risk.DefaultSimulationRiskPolicy;
import com.algoforge.service.risk.EmergencyStopService;
import com.algoforge.service.risk.PortfolioRiskManager;
import com.algoforge.service.risk.RiskConfigurationService;
import com.algoforge.service.risk.RiskEventService;
import com.algoforge.service.risk.dto.RiskDtos.AcknowledgeRiskEventRequest;
import com.algoforge.service.risk.dto.RiskDtos.EmergencyStopResponse;
import com.algoforge.service.risk.dto.RiskDtos.InitializePaperRiskProfileRequest;
import com.algoforge.service.risk.dto.RiskDtos.InstrumentRiskLimitResponse;
import com.algoforge.service.risk.dto.RiskDtos.PortfolioRiskLimitResponse;
import com.algoforge.service.risk.dto.RiskDtos.PortfolioRiskStateSummaryResponse;
import com.algoforge.service.risk.dto.RiskDtos.ReleaseRiskReservationRequest;
import com.algoforge.service.risk.dto.RiskDtos.ResetEmergencyStopRequest;
import com.algoforge.service.risk.dto.RiskDtos.RiskConfigurationResponse;
import com.algoforge.service.risk.dto.RiskDtos.RiskEntryEvaluationRequest;
import com.algoforge.service.risk.dto.RiskDtos.RiskEvaluationDecision;
import com.algoforge.service.risk.dto.RiskDtos.RiskEventResponse;
import com.algoforge.service.risk.dto.RiskDtos.RiskReservationReleaseResponse;
import com.algoforge.service.risk.dto.RiskDtos.SimulationRiskPolicyDefaultsResponse;
import com.algoforge.service.risk.dto.RiskDtos.StrategyRiskLimitResponse;
import com.algoforge.service.risk.dto.RiskDtos.TriggerEmergencyStopRequest;
import com.algoforge.service.risk.dto.RiskDtos.UpdateRiskConfigurationRequest;
import com.algoforge.service.risk.dto.RiskDtos.UpsertInstrumentRiskLimitRequest;
import com.algoforge.service.risk.dto.RiskDtos.UpsertPortfolioRiskLimitRequest;
import com.algoforge.service.risk.dto.RiskDtos.UpsertStrategyRiskLimitRequest;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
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

/** Thin REST controller for Domain I centralized risk decisions, configurations, limits, events, and emergency stops. */
@Validated
@RestController
@RequestMapping("/api/v1/risk")
public class RiskController {

    private static final int MAX_PAGE_SIZE = 100;

    private final PortfolioRiskManager portfolioRiskManager;
    private final RiskConfigurationService riskConfigurationService;
    private final EmergencyStopService emergencyStopService;
    private final RiskEventService riskEventService;

    public RiskController(
        PortfolioRiskManager portfolioRiskManager,
        RiskConfigurationService riskConfigurationService,
        EmergencyStopService emergencyStopService,
        RiskEventService riskEventService
    ) {
        this.portfolioRiskManager = portfolioRiskManager;
        this.riskConfigurationService = riskConfigurationService;
        this.emergencyStopService = emergencyStopService;
        this.riskEventService = riskEventService;
    }

    @GetMapping("/policies/simulation-defaults")
    @PreAuthorize("hasAuthority('RISK_READ')")
    public ResponseEntity<ApiResponse<SimulationRiskPolicyDefaultsResponse>> simulationDefaults(
        HttpServletRequest httpRequest
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            DefaultSimulationRiskPolicy.toResponse(),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @GetMapping("/portfolios/{portfolioUuid}/state")
    @PreAuthorize("hasAuthority('RISK_READ')")
    public ResponseEntity<ApiResponse<PortfolioRiskStateSummaryResponse>> getPortfolioRiskState(
        @PathVariable @ValidUuid String portfolioUuid,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        UUID uuid = MappingSupport.parseUuid(portfolioUuid, "portfolioUuid");
        return ResponseEntity.ok(ApiResponse.ok(
            portfolioRiskManager.getPortfolioRiskState(uuid, principal.userId(), hasAuditRead(principal)),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @PostMapping("/evaluate")
    @PreAuthorize("hasAnyAuthority('PAPER_TRADE_EXECUTE','LIVE_EXECUTION_CONTROL')")
    public ResponseEntity<ApiResponse<RiskEvaluationDecision>> evaluateEntry(
        @Valid @RequestBody RiskEntryEvaluationRequest request,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        String corrId = httpRequest.getHeader("X-Correlation-Id");
        RiskEvaluationDecision decision = portfolioRiskManager.evaluateEntry(
            request,
            principal.userId(),
            principal.authorities(),
            resolveClientIp(httpRequest),
            corrId
        );
        return ResponseEntity.ok(ApiResponse.ok(decision, corrId));
    }

    @PostMapping("/reservations/release")
    @PreAuthorize("hasAnyAuthority('PAPER_TRADE_EXECUTE','LIVE_EXECUTION_CONTROL')")
    public ResponseEntity<ApiResponse<RiskReservationReleaseResponse>> releaseReservation(
        @Valid @RequestBody ReleaseRiskReservationRequest request,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        String corrId = httpRequest.getHeader("X-Correlation-Id");
        return ResponseEntity.ok(ApiResponse.ok(
            portfolioRiskManager.releaseReservation(
                request,
                principal.userId(),
                principal.authorities(),
                resolveClientIp(httpRequest),
                corrId
            ),
            corrId
        ));
    }

    @GetMapping("/configurations/active")
    @PreAuthorize("hasAuthority('RISK_READ')")
    public ResponseEntity<ApiResponse<RiskConfigurationResponse>> getActiveConfiguration(
        @RequestParam(defaultValue = "PAPER") TradingMode mode,
        @RequestParam(required = false) String profileCode,
        @RequestParam(required = false) Long targetUserId,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        Long effectiveUserId = targetUserId != null ? targetUserId : principal.userId();
        return ResponseEntity.ok(ApiResponse.ok(
            riskConfigurationService.getActiveConfigurationForUser(
                effectiveUserId, mode, profileCode, principal.userId(), hasAuditRead(principal)
            ),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @GetMapping("/configurations/{configUuid}")
    @PreAuthorize("hasAuthority('RISK_READ')")
    public ResponseEntity<ApiResponse<RiskConfigurationResponse>> getConfigurationByUuid(
        @PathVariable @ValidUuid String configUuid,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        UUID uuid = MappingSupport.parseUuid(configUuid, "configUuid");
        return ResponseEntity.ok(ApiResponse.ok(
            riskConfigurationService.getConfigurationByUuid(uuid, principal.userId(), hasAuditRead(principal)),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @PostMapping("/configurations/initialize-paper-defaults")
    @PreAuthorize("hasAuthority('RISK_EDIT')")
    public ResponseEntity<ApiResponse<RiskConfigurationResponse>> initializePaperDefaults(
        @RequestParam(required = false) Long targetUserId,
        @Valid @RequestBody InitializePaperRiskProfileRequest request,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        String corrId = httpRequest.getHeader("X-Correlation-Id");
        Long effectiveUserId = targetUserId != null ? targetUserId : principal.userId();
        RiskConfigurationResponse created = riskConfigurationService.initializePaperSimulationDefaults(
            effectiveUserId, request, principal.userId(), resolveClientIp(httpRequest), corrId
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(created, corrId));
    }

    @PutMapping("/configurations")
    @PreAuthorize("hasAuthority('RISK_EDIT')")
    public ResponseEntity<ApiResponse<RiskConfigurationResponse>> updateConfiguration(
        @Valid @RequestBody UpdateRiskConfigurationRequest request,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        String corrId = httpRequest.getHeader("X-Correlation-Id");
        RiskConfigurationResponse updated = riskConfigurationService.createConfigurationVersion(
            request, principal.userId(), resolveClientIp(httpRequest), corrId
        );
        return ResponseEntity.ok(ApiResponse.ok(updated, corrId));
    }

    @PutMapping("/portfolios/{portfolioUuid}/limits")
    @PreAuthorize("hasAuthority('RISK_EDIT')")
    public ResponseEntity<ApiResponse<PortfolioRiskLimitResponse>> upsertPortfolioLimit(
        @PathVariable @ValidUuid String portfolioUuid,
        @Valid @RequestBody UpsertPortfolioRiskLimitRequest request,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        UUID uuid = MappingSupport.parseUuid(portfolioUuid, "portfolioUuid");
        String corrId = httpRequest.getHeader("X-Correlation-Id");
        return ResponseEntity.ok(ApiResponse.ok(
            riskConfigurationService.upsertPortfolioRiskLimit(
                uuid, request, principal.userId(), resolveClientIp(httpRequest), corrId
            ),
            corrId
        ));
    }

    @PutMapping("/strategies/{strategyVersionUuid}/limits")
    @PreAuthorize("hasAuthority('RISK_EDIT')")
    public ResponseEntity<ApiResponse<StrategyRiskLimitResponse>> upsertStrategyLimit(
        @PathVariable @ValidUuid String strategyVersionUuid,
        @Valid @RequestBody UpsertStrategyRiskLimitRequest request,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        UUID uuid = MappingSupport.parseUuid(strategyVersionUuid, "strategyVersionUuid");
        String corrId = httpRequest.getHeader("X-Correlation-Id");
        return ResponseEntity.ok(ApiResponse.ok(
            riskConfigurationService.upsertStrategyRiskLimit(
                uuid, request, principal.userId(), resolveClientIp(httpRequest), corrId
            ),
            corrId
        ));
    }

    @PutMapping("/instruments/{instrumentUuid}/limits")
    @PreAuthorize("hasAuthority('RISK_EDIT')")
    public ResponseEntity<ApiResponse<InstrumentRiskLimitResponse>> upsertInstrumentLimit(
        @PathVariable @ValidUuid String instrumentUuid,
        @Valid @RequestBody UpsertInstrumentRiskLimitRequest request,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        UUID uuid = MappingSupport.parseUuid(instrumentUuid, "instrumentUuid");
        String corrId = httpRequest.getHeader("X-Correlation-Id");
        return ResponseEntity.ok(ApiResponse.ok(
            riskConfigurationService.upsertInstrumentRiskLimit(
                uuid, request, principal.userId(), resolveClientIp(httpRequest), corrId
            ),
            corrId
        ));
    }

    @GetMapping("/events")
    @PreAuthorize("hasAuthority('RISK_READ')")
    public ResponseEntity<ApiResponse<PagedData<RiskEventResponse>>> listEvents(
        @RequestParam(required = false) @ValidUuid String portfolioUuid,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        UUID pUuid = (portfolioUuid == null || portfolioUuid.isBlank())
            ? null
            : MappingSupport.parseUuid(portfolioUuid, "portfolioUuid");
        return ResponseEntity.ok(ApiResponse.ok(
            riskEventService.listRiskEvents(
                pUuid, principal.userId(), hasAuditRead(principal), boundedPageable(page, size)
            ),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @PostMapping("/events/{eventUuid}/acknowledge")
    @PreAuthorize("hasAuthority('RISK_EVENT_ACKNOWLEDGE')")
    public ResponseEntity<ApiResponse<RiskEventResponse>> acknowledgeEvent(
        @PathVariable @ValidUuid String eventUuid,
        @Valid @RequestBody AcknowledgeRiskEventRequest request,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        UUID uuid = MappingSupport.parseUuid(eventUuid, "eventUuid");
        String corrId = httpRequest.getHeader("X-Correlation-Id");
        return ResponseEntity.ok(ApiResponse.ok(
            riskEventService.acknowledgeRiskEvent(
                uuid, request, principal.userId(), hasAuditRead(principal), resolveClientIp(httpRequest), corrId
            ),
            corrId
        ));
    }

    @GetMapping("/emergency-stops")
    @PreAuthorize("hasAuthority('RISK_READ')")
    public ResponseEntity<ApiResponse<PagedData<EmergencyStopResponse>>> listEmergencyStops(
        @RequestParam(required = false) @ValidUuid String portfolioUuid,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        UUID pUuid = (portfolioUuid == null || portfolioUuid.isBlank())
            ? null
            : MappingSupport.parseUuid(portfolioUuid, "portfolioUuid");
        return ResponseEntity.ok(ApiResponse.ok(
            emergencyStopService.listEmergencyStops(
                pUuid, principal.userId(), hasAuditRead(principal), boundedPageable(page, size)
            ),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @PostMapping("/emergency-stops/trigger")
    @PreAuthorize("hasAuthority('KILL_SWITCH_TRIGGER')")
    public ResponseEntity<ApiResponse<EmergencyStopResponse>> triggerEmergencyStop(
        @Valid @RequestBody TriggerEmergencyStopRequest request,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        String corrId = httpRequest.getHeader("X-Correlation-Id");
        EmergencyStopResponse created = emergencyStopService.triggerEmergencyStop(
            request, principal.userId(), resolveClientIp(httpRequest), corrId
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(created, corrId));
    }

    @PostMapping("/emergency-stops/{stopUuid}/reset")
    @PreAuthorize("hasAuthority('KILL_SWITCH_RESET')")
    public ResponseEntity<ApiResponse<EmergencyStopResponse>> resetEmergencyStop(
        @PathVariable @ValidUuid String stopUuid,
        @Valid @RequestBody ResetEmergencyStopRequest request,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        UUID uuid = MappingSupport.parseUuid(stopUuid, "stopUuid");
        String corrId = httpRequest.getHeader("X-Correlation-Id");
        return ResponseEntity.ok(ApiResponse.ok(
            emergencyStopService.resetEmergencyStop(
                uuid,
                request,
                principal.userId(),
                hasAuditRead(principal),
                resolveClientIp(httpRequest),
                corrId
            ),
            corrId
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
