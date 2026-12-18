package com.algoforge.service.audit;

import com.algoforge.common.api.PagedData;
import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.exception.ResourceNotFoundException;
import com.algoforge.entity.ServiceHealthEventEntity;
import com.algoforge.entity.SystemEventEntity;
import com.algoforge.enums.EmergencyStopScope;
import com.algoforge.enums.OutboxPublishStatus;
import com.algoforge.enums.ServiceHealthStatus;
import com.algoforge.repository.EmergencyStopEventRepository;
import com.algoforge.repository.OutboxEventRepository;
import com.algoforge.repository.PaperTradingSessionRepository;
import com.algoforge.repository.ServiceHealthEventRepository;
import com.algoforge.repository.SystemEventRepository;
import com.algoforge.service.audit.dto.AuditAndMonitoringDtos.PlatformHealthSummaryResponse;
import com.algoforge.service.audit.dto.AuditAndMonitoringDtos.RecordServiceHealthCommand;
import com.algoforge.service.audit.dto.AuditAndMonitoringDtos.RecordSystemEventCommand;
import com.algoforge.service.audit.dto.AuditAndMonitoringDtos.ServiceHealthEventResponse;
import com.algoforge.service.audit.dto.AuditAndMonitoringDtos.ServiceHealthFilter;
import com.algoforge.service.audit.dto.AuditAndMonitoringDtos.SystemEventFilter;
import com.algoforge.service.audit.dto.AuditAndMonitoringDtos.SystemEventResponse;
import jakarta.persistence.EntityManagerFactory;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/**
 * Append-only system event and service health monitoring service supporting live measurable
 * checks across MySQL database, Spring/JPA backend, paper-trading engine, and explicit disabled
 * status for Delta Exchange without inventing healthy states or mutating history.
 */
@Service
public class SystemMonitoringService {

    public static final String COMPONENT_DATABASE = "MYSQL_DATABASE";
    public static final String COMPONENT_BACKEND = "ALGOFORGE_BACKEND";
    public static final String COMPONENT_PAPER_ENGINE = "PAPER_TRADING_ENGINE";
    public static final String COMPONENT_DELTA_EXCHANGE = "DELTA_INDIA_EXCHANGE";

    private static final int MAX_NAME_LENGTH = 64;
    private static final int MAX_ERROR_MESSAGE_LENGTH = 255;

    private final SystemEventRepository systemEventRepository;
    private final ServiceHealthEventRepository serviceHealthEventRepository;
    private final PaperTradingSessionRepository paperSessionRepository;
    private final EmergencyStopEventRepository emergencyStopEventRepository;
    private final OutboxEventRepository outboxEventRepository;
    private final DataSource dataSource;
    private final EntityManagerFactory entityManagerFactory;
    private final ObjectMapper objectMapper;
    private final Clock utcClock;
    private final boolean deltaExchangeEnabled;

    public SystemMonitoringService(
        SystemEventRepository systemEventRepository,
        ServiceHealthEventRepository serviceHealthEventRepository,
        PaperTradingSessionRepository paperSessionRepository,
        EmergencyStopEventRepository emergencyStopEventRepository,
        OutboxEventRepository outboxEventRepository,
        DataSource dataSource,
        EntityManagerFactory entityManagerFactory,
        ObjectMapper objectMapper,
        Clock utcClock,
        @Value("${algoforge.exchange.delta-india.enabled:false}") boolean deltaExchangeEnabled
    ) {
        this.systemEventRepository = systemEventRepository;
        this.serviceHealthEventRepository = serviceHealthEventRepository;
        this.paperSessionRepository = paperSessionRepository;
        this.emergencyStopEventRepository = emergencyStopEventRepository;
        this.outboxEventRepository = outboxEventRepository;
        this.dataSource = dataSource;
        this.entityManagerFactory = entityManagerFactory;
        this.objectMapper = objectMapper;
        this.utcClock = utcClock;
        this.deltaExchangeEnabled = deltaExchangeEnabled;
    }

    @Transactional
    public SystemEventResponse recordSystemEvent(RecordSystemEventCommand command) {
        if (command == null) {
            throw new BusinessRuleViolationException("INVALID_SYSTEM_EVENT", "System event command is required.");
        }
        String serviceName = AuditServiceSupport.requireNonBlankText(
            command.serviceName(),
            "INVALID_SERVICE_NAME",
            "serviceName is required.",
            MAX_NAME_LENGTH
        );
        String eventCode = AuditServiceSupport.requireNonBlankText(
            command.eventCode(),
            "INVALID_EVENT_CODE",
            "eventCode is required.",
            MAX_NAME_LENGTH
        );
        if (command.severity() == null) {
            throw new BusinessRuleViolationException("INVALID_SEVERITY", "severity is required.");
        }

        SystemEventEntity entity = new SystemEventEntity();
        entity.setServiceName(serviceName);
        entity.setEventCode(eventCode);
        entity.setSeverity(command.severity());
        entity.setCorrelationId(AuditServiceSupport.resolveCorrelationId(command.correlationId()));
        entity.setPayloadJson(AuditServiceSupport.serializeJsonOrNull(objectMapper, command.payload()));
        entity.setOccurredAtUtc(nowUtcMicros());

        SystemEventEntity saved = systemEventRepository.saveAndFlush(entity);
        return AuditServiceSupport.toSystemEventResponse(saved);
    }

    @Transactional
    public ServiceHealthEventResponse recordServiceHealthEvent(RecordServiceHealthCommand command) {
        if (command == null) {
            throw new BusinessRuleViolationException("INVALID_HEALTH_EVENT", "Service health command is required.");
        }
        String componentName = AuditServiceSupport.requireNonBlankText(
            command.componentName(),
            "INVALID_COMPONENT_NAME",
            "componentName is required.",
            MAX_NAME_LENGTH
        );
        if (command.healthStatus() == null) {
            throw new BusinessRuleViolationException("INVALID_HEALTH_STATUS", "healthStatus is required.");
        }
        if (command.latencyMs() != null && command.latencyMs() < 0) {
            throw new BusinessRuleViolationException("INVALID_LATENCY", "latencyMs must be non-negative.");
        }

        ServiceHealthEventEntity entity = persistHealthEvent(
            componentName,
            command.healthStatus(),
            command.latencyMs(),
            command.errorMessage(),
            nowUtcMicros()
        );
        return AuditServiceSupport.toServiceHealthResponse(entity);
    }

    @Transactional
    @PreAuthorize("hasAuthority('SYSTEM_MONITOR_READ')")
    public PlatformHealthSummaryResponse checkAndRecordCoreComponentHealth() {
        Instant nowUtc = nowUtcMicros();
        ServiceHealthEventResponse dbHealth = AuditServiceSupport.toServiceHealthResponse(probeDatabase(nowUtc));
        ServiceHealthEventResponse backendHealth = AuditServiceSupport.toServiceHealthResponse(
            probeBackend(dbHealth.healthStatus(), nowUtc)
        );
        ServiceHealthEventResponse paperHealth = AuditServiceSupport.toServiceHealthResponse(
            probePaperEngine(dbHealth.healthStatus(), nowUtc)
        );
        ServiceHealthEventResponse deltaHealth = AuditServiceSupport.toServiceHealthResponse(
            probeDeltaExchange(nowUtc)
        );

        return new PlatformHealthSummaryResponse(
            nowUtc,
            deltaExchangeEnabled,
            List.of(dbHealth, backendHealth, paperHealth, deltaHealth)
        );
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('SYSTEM_MONITOR_READ')")
    public PagedData<SystemEventResponse> querySystemEvents(SystemEventFilter filter, Pageable pageable) {
        Pageable bounded = AuditServiceSupport.normalizePageable(pageable);
        SystemEventFilter safe = filter != null
            ? filter
            : new SystemEventFilter(null, null, null, null, null, null);
        AuditServiceSupport.validateDateRange(safe.fromUtc(), safe.toUtc());

        Page<SystemEventEntity> page = systemEventRepository.findFilteredSystemEvents(
            AuditServiceSupport.normalizeBlankToNull(safe.serviceName()),
            AuditServiceSupport.normalizeBlankToNull(safe.eventCode()),
            safe.severity(),
            AuditServiceSupport.normalizeBlankToNull(safe.correlationId()),
            safe.fromUtc(),
            safe.toUtc(),
            bounded
        );
        return PagedData.fromPage(page, AuditServiceSupport::toSystemEventResponse);
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('SYSTEM_MONITOR_READ')")
    public PagedData<ServiceHealthEventResponse> queryServiceHealthHistory(
        ServiceHealthFilter filter,
        Pageable pageable
    ) {
        Pageable bounded = AuditServiceSupport.normalizePageable(pageable);
        ServiceHealthFilter safe = filter != null
            ? filter
            : new ServiceHealthFilter(null, null, null, null);
        AuditServiceSupport.validateDateRange(safe.fromUtc(), safe.toUtc());

        Page<ServiceHealthEventEntity> page = serviceHealthEventRepository.findFilteredHealthEvents(
            AuditServiceSupport.normalizeBlankToNull(safe.componentName()),
            safe.healthStatus(),
            safe.fromUtc(),
            safe.toUtc(),
            bounded
        );
        return PagedData.fromPage(page, AuditServiceSupport::toServiceHealthResponse);
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('SYSTEM_MONITOR_READ')")
    public PagedData<ServiceHealthEventResponse> getLatestHealthStatuses(Pageable pageable) {
        Pageable bounded = AuditServiceSupport.normalizePageable(pageable);
        Page<ServiceHealthEventEntity> latestPage = serviceHealthEventRepository.findLatestPerComponent(bounded);
        return PagedData.fromPage(latestPage, AuditServiceSupport::toServiceHealthResponse);
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('SYSTEM_MONITOR_READ')")
    public ServiceHealthEventResponse getComponentLatestHealth(String componentName) {
        String safeComponent = AuditServiceSupport.requireNonBlankText(
            componentName,
            "INVALID_COMPONENT_NAME",
            "componentName is required.",
            MAX_NAME_LENGTH
        );
        ServiceHealthEventEntity entity = serviceHealthEventRepository
            .findTopByComponentNameOrderByCheckedAtUtcDescIdDesc(safeComponent)
            .orElseThrow(() -> new ResourceNotFoundException(
                "COMPONENT_HEALTH_NOT_FOUND",
                "No health check events recorded for component: " + safeComponent
            ));
        return AuditServiceSupport.toServiceHealthResponse(entity);
    }

    private ServiceHealthEventEntity probeDatabase(Instant checkedAtUtc) {
        long startNanos = System.nanoTime();
        try (
            Connection conn = dataSource.getConnection();
            PreparedStatement ps = conn.prepareStatement("SELECT 1");
            ResultSet rs = ps.executeQuery()
        ) {
            int latencyMs = elapsedMillis(startNanos);
            if (rs.next() && rs.getInt(1) == 1) {
                return persistHealthEvent(COMPONENT_DATABASE, ServiceHealthStatus.UP, latencyMs, null, checkedAtUtc);
            }
            return persistHealthEvent(
                COMPONENT_DATABASE,
                ServiceHealthStatus.DEGRADED,
                latencyMs,
                "Database validation query returned unexpected result.",
                checkedAtUtc
            );
        } catch (Exception ex) {
            return persistHealthEvent(
                COMPONENT_DATABASE,
                ServiceHealthStatus.DOWN,
                elapsedMillis(startNanos),
                "Database connectivity check failed: " + ex.getClass().getSimpleName(),
                checkedAtUtc
            );
        }
    }

    private ServiceHealthEventEntity probeBackend(ServiceHealthStatus dbStatus, Instant checkedAtUtc) {
        long startNanos = System.nanoTime();
        if (entityManagerFactory == null || !entityManagerFactory.isOpen()) {
            return persistHealthEvent(
                COMPONENT_BACKEND,
                ServiceHealthStatus.DOWN,
                elapsedMillis(startNanos),
                "EntityManagerFactory is closed.",
                checkedAtUtc
            );
        }
        if (dbStatus == ServiceHealthStatus.DOWN || dbStatus == ServiceHealthStatus.DEGRADED) {
            return persistHealthEvent(
                COMPONENT_BACKEND,
                ServiceHealthStatus.DEGRADED,
                elapsedMillis(startNanos),
                "Backend runtime active, but primary MySQL database is " + dbStatus + ".",
                checkedAtUtc
            );
        }
        return persistHealthEvent(COMPONENT_BACKEND, ServiceHealthStatus.UP, elapsedMillis(startNanos), null, checkedAtUtc);
    }

    private ServiceHealthEventEntity probePaperEngine(ServiceHealthStatus dbStatus, Instant checkedAtUtc) {
        long startNanos = System.nanoTime();
        if (dbStatus == ServiceHealthStatus.DOWN) {
            return persistHealthEvent(
                COMPONENT_PAPER_ENGINE,
                ServiceHealthStatus.DOWN,
                elapsedMillis(startNanos),
                "Paper trading engine unavailable while database is DOWN.",
                checkedAtUtc
            );
        }
        try {
            paperSessionRepository.count();
            boolean globalOrPaperStopActive = !emergencyStopEventRepository
                .findByIsActiveTrueAndScopeInOrderByTriggeredAtUtcDescIdDesc(
                    List.of(EmergencyStopScope.GLOBAL, EmergencyStopScope.PAPER_ONLY),
                    PageRequest.of(0, 1)
                )
                .isEmpty();
            long pendingRecoveryCount = outboxEventRepository.countByAggregateTypeAndPublishStatus(
                "PAPER_ORDER_RECOVERY",
                OutboxPublishStatus.PENDING
            );
            int latencyMs = elapsedMillis(startNanos);

            if (globalOrPaperStopActive) {
                return persistHealthEvent(
                    COMPONENT_PAPER_ENGINE,
                    ServiceHealthStatus.DEGRADED,
                    latencyMs,
                    "Global or paper emergency stop is active; new paper risk approvals halted.",
                    checkedAtUtc
                );
            }
            if (pendingRecoveryCount > 0L) {
                return persistHealthEvent(
                    COMPONENT_PAPER_ENGINE,
                    ServiceHealthStatus.DEGRADED,
                    latencyMs,
                    "Pending PAPER_ORDER_RECOVERY markers detected: " + pendingRecoveryCount,
                    checkedAtUtc
                );
            }
            return persistHealthEvent(COMPONENT_PAPER_ENGINE, ServiceHealthStatus.UP, latencyMs, null, checkedAtUtc);
        } catch (Exception ex) {
            return persistHealthEvent(
                COMPONENT_PAPER_ENGINE,
                ServiceHealthStatus.DOWN,
                elapsedMillis(startNanos),
                "Paper trading engine probe failed: " + ex.getClass().getSimpleName(),
                checkedAtUtc
            );
        }
    }

    private ServiceHealthEventEntity probeDeltaExchange(Instant checkedAtUtc) {
        if (!deltaExchangeEnabled) {
            return persistHealthEvent(
                COMPONENT_DELTA_EXCHANGE,
                ServiceHealthStatus.STANDBY,
                0,
                "Delta Exchange integration disabled by configuration (algoforge.exchange.delta-india.enabled=false).",
                checkedAtUtc
            );
        }
        return persistHealthEvent(
            COMPONENT_DELTA_EXCHANGE,
            ServiceHealthStatus.DOWN,
            null,
            "Delta Exchange live connectivity adapter is not active.",
            checkedAtUtc
        );
    }

    private ServiceHealthEventEntity persistHealthEvent(
        String componentName,
        ServiceHealthStatus healthStatus,
        Integer latencyMs,
        String errorMessage,
        Instant checkedAtUtc
    ) {
        ServiceHealthEventEntity entity = new ServiceHealthEventEntity();
        entity.setComponentName(componentName);
        entity.setHealthStatus(healthStatus);
        entity.setLatencyMs(latencyMs);
        entity.setErrorMessage(AuditServiceSupport.truncateNullable(errorMessage, MAX_ERROR_MESSAGE_LENGTH));
        entity.setCheckedAtUtc(checkedAtUtc);
        return serviceHealthEventRepository.saveAndFlush(entity);
    }

    private Instant nowUtcMicros() {
        return utcClock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private static int elapsedMillis(long startNanos) {
        long ms = Math.max(0L, (System.nanoTime() - startNanos) / 1_000_000L);
        return (int) Math.min(Integer.MAX_VALUE, ms);
    }
}
