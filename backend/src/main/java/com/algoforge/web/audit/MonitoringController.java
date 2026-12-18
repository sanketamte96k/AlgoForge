package com.algoforge.web.audit;

import com.algoforge.common.api.ApiResponse;
import com.algoforge.common.api.PagedData;
import com.algoforge.enums.ServiceHealthStatus;
import com.algoforge.enums.SystemEventSeverity;
import com.algoforge.service.audit.SystemMonitoringService;
import com.algoforge.service.audit.dto.AuditAndMonitoringDtos.ServiceHealthEventResponse;
import com.algoforge.service.audit.dto.AuditAndMonitoringDtos.ServiceHealthFilter;
import com.algoforge.service.audit.dto.AuditAndMonitoringDtos.SystemEventFilter;
import com.algoforge.service.audit.dto.AuditAndMonitoringDtos.SystemEventResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Strictly read-only REST API for system event history and recorded component health snapshots.
 * Read endpoints do not trigger heavy active probes or expose secret configuration.
 */
@Validated
@RestController
@RequestMapping("/api/v1/monitoring")
@PreAuthorize("hasAuthority('SYSTEM_MONITOR_READ')")
public class MonitoringController {

    private static final int MAX_PAGE_SIZE = 100;

    private final SystemMonitoringService systemMonitoringService;

    public MonitoringController(SystemMonitoringService systemMonitoringService) {
        this.systemMonitoringService = systemMonitoringService;
    }

    @GetMapping("/system-events")
    public ResponseEntity<ApiResponse<PagedData<SystemEventResponse>>> querySystemEvents(
        @RequestParam(required = false) @Size(max = 64) String serviceName,
        @RequestParam(required = false) @Size(max = 64) String eventCode,
        @RequestParam(required = false) SystemEventSeverity severity,
        @RequestParam(required = false) @Size(max = 64) String correlationId,
        @RequestParam(required = false) Instant fromUtc,
        @RequestParam(required = false) Instant toUtc,
        @RequestParam(defaultValue = "0") @Min(0) int page,
        @RequestParam(defaultValue = "20") @Min(1) @Max(MAX_PAGE_SIZE) int size,
        HttpServletRequest httpRequest
    ) {
        PagedData<SystemEventResponse> result = systemMonitoringService.querySystemEvents(
            new SystemEventFilter(serviceName, eventCode, severity, correlationId, fromUtc, toUtc),
            PageRequest.of(page, size)
        );
        return ResponseEntity.ok(ApiResponse.ok(result, httpRequest.getHeader("X-Correlation-Id")));
    }

    @GetMapping("/service-health")
    public ResponseEntity<ApiResponse<PagedData<ServiceHealthEventResponse>>> queryServiceHealthHistory(
        @RequestParam(required = false) @Size(max = 64) String componentName,
        @RequestParam(required = false) ServiceHealthStatus healthStatus,
        @RequestParam(required = false) Instant fromUtc,
        @RequestParam(required = false) Instant toUtc,
        @RequestParam(defaultValue = "0") @Min(0) int page,
        @RequestParam(defaultValue = "20") @Min(1) @Max(MAX_PAGE_SIZE) int size,
        HttpServletRequest httpRequest
    ) {
        PagedData<ServiceHealthEventResponse> result = systemMonitoringService.queryServiceHealthHistory(
            new ServiceHealthFilter(componentName, healthStatus, fromUtc, toUtc),
            PageRequest.of(page, size)
        );
        return ResponseEntity.ok(ApiResponse.ok(result, httpRequest.getHeader("X-Correlation-Id")));
    }

    @GetMapping("/service-health/latest")
    public ResponseEntity<ApiResponse<PagedData<ServiceHealthEventResponse>>> getLatestServiceHealth(
        @RequestParam(defaultValue = "0") @Min(0) int page,
        @RequestParam(defaultValue = "20") @Min(1) @Max(MAX_PAGE_SIZE) int size,
        HttpServletRequest httpRequest
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            systemMonitoringService.getLatestHealthStatuses(PageRequest.of(page, size)),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @GetMapping("/service-health/{componentName}")
    public ResponseEntity<ApiResponse<ServiceHealthEventResponse>> getComponentLatestHealth(
        @PathVariable @NotBlank @Size(max = 64) String componentName,
        HttpServletRequest httpRequest
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            systemMonitoringService.getComponentLatestHealth(componentName),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }
}
