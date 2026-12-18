package com.algoforge.repository;

import com.algoforge.entity.SecurityEventEntity;
import com.algoforge.enums.SecurityEventOutcome;
import com.algoforge.enums.SecurityEventSeverity;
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

public interface SecurityEventRepository extends JpaRepository<SecurityEventEntity, Long> {

    Optional<SecurityEventEntity> findByExternalUuid(UUID externalUuid);

    /**
     * @deprecated Unbounded user security history; use
     *     {@link #findByUser_IdOrderByOccurredAtUtcDescIdDesc(Long, Pageable)}
     *     or {@link #findSliceByUserBeforeCursor(Long, Instant, Long, Pageable)} instead.
     */
    @Deprecated(since = "16.4.1.2")
    List<SecurityEventEntity> findByUser_IdOrderByOccurredAtUtcDesc(Long userId);

    Page<SecurityEventEntity> findByUser_IdOrderByOccurredAtUtcDescIdDesc(Long userId, Pageable pageable);

    @Query("""
        SELECT se
          FROM SecurityEventEntity se
         WHERE se.user.id = :userId
           AND (
               se.occurredAtUtc < :cursorOccurredAtUtc
               OR (se.occurredAtUtc = :cursorOccurredAtUtc AND se.id < :cursorId)
           )
         ORDER BY se.occurredAtUtc DESC, se.id DESC
        """)
    Slice<SecurityEventEntity> findSliceByUserBeforeCursor(
        @Param("userId") Long userId,
        @Param("cursorOccurredAtUtc") Instant cursorOccurredAtUtc,
        @Param("cursorId") Long cursorId,
        Pageable pageable
    );

    /**
     * @deprecated Unbounded security event type history; use
     *     {@link #findBySecurityEventTypeOrderByOccurredAtUtcDescIdDesc(String, Pageable)} instead.
     */
    @Deprecated(since = "16.4.1.2")
    List<SecurityEventEntity> findBySecurityEventTypeOrderByOccurredAtUtcDesc(String securityEventType);

    Page<SecurityEventEntity> findBySecurityEventTypeOrderByOccurredAtUtcDescIdDesc(
        String securityEventType,
        Pageable pageable
    );

    @Query("""
        SELECT se
          FROM SecurityEventEntity se
         WHERE (:securityEventType IS NULL OR se.securityEventType = :securityEventType)
           AND (:severity IS NULL OR se.severity = :severity)
           AND (:outcome IS NULL OR se.outcome = :outcome)
           AND (:userId IS NULL OR se.user.id = :userId)
           AND (:fromUtc IS NULL OR se.occurredAtUtc >= :fromUtc)
           AND (:toUtc IS NULL OR se.occurredAtUtc <= :toUtc)
         ORDER BY se.occurredAtUtc DESC, se.id DESC
        """)
    Page<SecurityEventEntity> findFilteredSecurityEvents(
        @Param("securityEventType") String securityEventType,
        @Param("severity") SecurityEventSeverity severity,
        @Param("outcome") SecurityEventOutcome outcome,
        @Param("userId") Long userId,
        @Param("fromUtc") Instant fromUtc,
        @Param("toUtc") Instant toUtc,
        Pageable pageable
    );
}
