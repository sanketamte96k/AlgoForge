package com.algoforge.service.risk;

import com.algoforge.entity.EmergencyStopEventEntity;
import com.algoforge.entity.PortfolioEntity;
import java.time.Instant;

/**
 * Future execution integration contract triggered by emergency or daily risk stops.
 * In Phase 16.4.2.7, implementations record integration intent without placing or cancelling
 * live exchange orders or fabricating closure results.
 */
public interface EmergencyExecutionControlPort {

    EmergencyControlDispatchResult requestPendingEntriesCancellation(
        PortfolioEntity portfolio,
        EmergencyStopEventEntity stopEvent,
        String correlationId,
        Instant occurredAtUtc
    );

    EmergencyControlDispatchResult requestEmergencyPositionClose(
        PortfolioEntity portfolio,
        EmergencyStopEventEntity stopEvent,
        String correlationId,
        Instant occurredAtUtc
    );

    record EmergencyControlDispatchResult(
        int affectedPendingOrdersCount,
        int affectedOpenPositionsCount,
        boolean executed,
        boolean reconciliationRequired,
        String statusCode
    ) {
    }
}
