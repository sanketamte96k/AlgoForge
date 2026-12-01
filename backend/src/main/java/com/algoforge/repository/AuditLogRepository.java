package com.algoforge.repository;

import com.algoforge.entity.AuditLogEntity;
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

public interface AuditLogRepository extends JpaRepository<AuditLogEntity, Long> {

    Optional<AuditLogEntity> findByExternalUuid(UUID externalUuid);

    /**
     * @deprecated Unbounded audit history; use
     *     {@link #findByEventTypeOrderByOccurredAtUtcDescIdDesc(String, Pageable)}
     *     or {@link #findSliceByEventTypeBeforeCursor(String, Instant, Long, Pageable)} instead.
     */
    @Deprecated(since = "16.4.1.2")
    List<AuditLogEntity> findByEventTypeOrderByOccurredAtUtcDesc(String eventType);

    Page<AuditLogEntity> findByEventTypeOrderByOccurredAtUtcDescIdDesc(String eventType, Pageable pageable);

    @Query("""
        SELECT al
          FROM AuditLogEntity al
         WHERE al.eventType = :eventType
           AND (
               al.occurredAtUtc < :cursorOccurredAtUtc
               OR (al.occurredAtUtc = :cursorOccurredAtUtc AND al.id < :cursorId)
           )
         ORDER BY al.occurredAtUtc DESC, al.id DESC
        """)
    Slice<AuditLogEntity> findSliceByEventTypeBeforeCursor(
        @Param("eventType") String eventType,
        @Param("cursorOccurredAtUtc") Instant cursorOccurredAtUtc,
        @Param("cursorId") Long cursorId,
        Pageable pageable
    );

    /**
     * @deprecated Unbounded entity audit trail; use
     *     {@link #findByEntityTypeAndEntityIdOrderByOccurredAtUtcDescIdDesc(String, String, Pageable)} instead.
     */
    @Deprecated(since = "16.4.1.2")
    List<AuditLogEntity> findByEntityTypeAndEntityIdOrderByOccurredAtUtcDesc(String entityType, String entityId);

    Page<AuditLogEntity> findByEntityTypeAndEntityIdOrderByOccurredAtUtcDescIdDesc(
        String entityType,
        String entityId,
        Pageable pageable
    );

    /**
     * @deprecated Unbounded actor audit trail; use
     *     {@link #findByActorUser_IdOrderByOccurredAtUtcDescIdDesc(Long, Pageable)} instead.
     */
    @Deprecated(since = "16.4.1.2")
    List<AuditLogEntity> findByActorUser_IdOrderByOccurredAtUtcDesc(Long actorUserId);

    Page<AuditLogEntity> findByActorUser_IdOrderByOccurredAtUtcDescIdDesc(Long actorUserId, Pageable pageable);

    List<AuditLogEntity> findByCorrelationId(String correlationId);

    Slice<AuditLogEntity> findByCorrelationIdOrderByIdAsc(String correlationId, Pageable pageable);
}
