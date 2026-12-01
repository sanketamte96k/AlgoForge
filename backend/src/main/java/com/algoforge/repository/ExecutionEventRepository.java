package com.algoforge.repository;

import com.algoforge.entity.ExecutionEventEntity;
import com.algoforge.enums.ExecutionEventSeverity;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ExecutionEventRepository extends JpaRepository<ExecutionEventEntity, Long> {

    Optional<ExecutionEventEntity> findByExternalUuid(UUID externalUuid);

    /**
     * @deprecated Unbounded execution event scan; use
     *     {@link #findByOrder_IdOrderByOccurredAtUtcDescIdDesc(Long, Pageable)} instead.
     */
    @Deprecated(since = "16.4.1.2")
    List<ExecutionEventEntity> findByOrder_IdOrderByOccurredAtUtcDesc(Long orderId);

    Slice<ExecutionEventEntity> findByOrder_IdOrderByOccurredAtUtcDescIdDesc(Long orderId, Pageable pageable);

    /**
     * @deprecated Unbounded severity event scan; use
     *     {@link #findByEventSeverityOrderByOccurredAtUtcDescIdDesc(ExecutionEventSeverity, Pageable)}
     *     or {@link #findSliceBySeverityBeforeCursor(ExecutionEventSeverity, Instant, Long, Pageable)} instead.
     */
    @Deprecated(since = "16.4.1.2")
    List<ExecutionEventEntity> findByEventSeverityOrderByOccurredAtUtcDesc(ExecutionEventSeverity eventSeverity);

    Page<ExecutionEventEntity> findByEventSeverityOrderByOccurredAtUtcDescIdDesc(
        ExecutionEventSeverity eventSeverity,
        Pageable pageable
    );

    @Query("""
        SELECT ee
          FROM ExecutionEventEntity ee
         WHERE ee.eventSeverity = :eventSeverity
           AND (
               ee.occurredAtUtc < :cursorOccurredAtUtc
               OR (ee.occurredAtUtc = :cursorOccurredAtUtc AND ee.id < :cursorId)
           )
         ORDER BY ee.occurredAtUtc DESC, ee.id DESC
        """)
    Slice<ExecutionEventEntity> findSliceBySeverityBeforeCursor(
        @Param("eventSeverity") ExecutionEventSeverity eventSeverity,
        @Param("cursorOccurredAtUtc") Instant cursorOccurredAtUtc,
        @Param("cursorId") Long cursorId,
        Pageable pageable
    );
}
