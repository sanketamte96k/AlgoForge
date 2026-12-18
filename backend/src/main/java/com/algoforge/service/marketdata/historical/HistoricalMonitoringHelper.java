package com.algoforge.service.marketdata.historical;

import com.algoforge.enums.SystemEventSeverity;
import com.algoforge.service.audit.SystemMonitoringService;
import com.algoforge.service.audit.dto.AuditAndMonitoringDtos.RecordSystemEventCommand;
import java.util.Map;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Emits coarse-grained historical ingestion lifecycle, conflict, gap, and rate-limit events to
 * {@code system_events} in an isolated {@code REQUIRES_NEW} transaction so diagnostics survive
 * caller batch rollbacks. Never writes per-candle events.
 */
@Component
public class HistoricalMonitoringHelper {

    public static final String SERVICE_NAME = "HISTORICAL_MARKET_DATA_ENGINE";
    private static final Logger log = LoggerFactory.getLogger(HistoricalMonitoringHelper.class);

    private final SystemMonitoringService systemMonitoringService;
    private final TransactionTemplate requiresNewTx;

    public HistoricalMonitoringHelper(
        SystemMonitoringService systemMonitoringService,
        PlatformTransactionManager transactionManager
    ) {
        this.systemMonitoringService = Objects.requireNonNull(systemMonitoringService, "systemMonitoringService must not be null");
        TransactionTemplate template = new TransactionTemplate(
            Objects.requireNonNull(transactionManager, "transactionManager must not be null")
        );
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.requiresNewTx = template;
    }

    public void recordEvent(
        String eventCode,
        SystemEventSeverity severity,
        String correlationId,
        Map<String, ?> payload
    ) {
        try {
            requiresNewTx.executeWithoutResult(status ->
                systemMonitoringService.recordSystemEvent(new RecordSystemEventCommand(
                    SERVICE_NAME,
                    eventCode,
                    severity,
                    correlationId,
                    payload
                ))
            );
        } catch (Exception ex) {
            log.warn("Failed to persist historical monitoring event {}: {}", eventCode, ex.getMessage());
        }
    }
}
