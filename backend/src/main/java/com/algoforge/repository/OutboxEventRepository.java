package com.algoforge.repository;

import com.algoforge.entity.OutboxEventEntity;
import com.algoforge.enums.OutboxPublishStatus;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OutboxEventRepository extends JpaRepository<OutboxEventEntity, Long> {

    Optional<OutboxEventEntity> findByIdempotencyKey(String idempotencyKey);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT oe FROM OutboxEventEntity oe WHERE oe.id = :id")
    Optional<OutboxEventEntity> findByIdForUpdate(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT oe FROM OutboxEventEntity oe WHERE oe.idempotencyKey = :idempotencyKey")
    Optional<OutboxEventEntity> findByIdempotencyKeyForUpdate(@Param("idempotencyKey") String idempotencyKey);

    @Query(
        value = """
            SELECT *
              FROM outbox_events FORCE INDEX (idx_outbox_pending)
             WHERE publish_status = 'PENDING'
             ORDER BY created_at_utc ASC, id ASC
             LIMIT :limit
            FOR UPDATE SKIP LOCKED
            """,
        nativeQuery = true
    )
    List<OutboxEventEntity> claimPendingBatchForUpdateSkipLocked(@Param("limit") int limit);

    @Query(
        value = """
            SELECT *
              FROM outbox_events
             WHERE aggregate_type = :aggregateType
               AND publish_status = 'PENDING'
             ORDER BY created_at_utc ASC, id ASC
             LIMIT :limit
            FOR UPDATE SKIP LOCKED
            """,
        nativeQuery = true
    )
    List<OutboxEventEntity> claimPendingBatchByAggregateTypeForUpdateSkipLocked(
        @Param("aggregateType") String aggregateType,
        @Param("limit") int limit
    );

    /**
     * @deprecated Unbounded read-only outbox scan; for queue monitoring use
     *     {@link #findByPublishStatusOrderByCreatedAtUtcAscIdAsc(OutboxPublishStatus, Pageable)}
     *     or {@link #findNextSliceByPublishStatusAfterCursor(OutboxPublishStatus, Instant, Long, Pageable)}.
     *     For concurrent dispatcher claiming, always use {@link #claimPendingBatchForUpdateSkipLocked(int)}.
     */
    @Deprecated(since = "16.4.1.2")
    List<OutboxEventEntity> findByPublishStatusOrderByCreatedAtUtcAsc(OutboxPublishStatus publishStatus);

    Page<OutboxEventEntity> findByPublishStatusOrderByCreatedAtUtcAscIdAsc(
        OutboxPublishStatus publishStatus,
        Pageable pageable
    );

    @Query("""
        SELECT oe
          FROM OutboxEventEntity oe
         WHERE oe.publishStatus = :publishStatus
           AND (
               oe.createdAtUtc > :cursorCreatedAtUtc
               OR (oe.createdAtUtc = :cursorCreatedAtUtc AND oe.id > :cursorId)
           )
         ORDER BY oe.createdAtUtc ASC, oe.id ASC
        """)
    Slice<OutboxEventEntity> findNextSliceByPublishStatusAfterCursor(
        @Param("publishStatus") OutboxPublishStatus publishStatus,
        @Param("cursorCreatedAtUtc") Instant cursorCreatedAtUtc,
        @Param("cursorId") Long cursorId,
        Pageable pageable
    );

    List<OutboxEventEntity> findByCorrelationId(String correlationId);

    Slice<OutboxEventEntity> findByCorrelationIdOrderByIdAsc(String correlationId, Pageable pageable);

    Slice<OutboxEventEntity> findByAggregateTypeAndAggregateIdAndPublishStatusAndIdGreaterThanOrderByIdAsc(
        String aggregateType,
        Long aggregateId,
        OutboxPublishStatus publishStatus,
        Long afterId,
        Pageable pageable
    );

    long countByAggregateTypeAndPublishStatus(String aggregateType, OutboxPublishStatus publishStatus);

    boolean existsByAggregateTypeAndAggregateIdAndPublishStatus(
        String aggregateType,
        Long aggregateId,
        OutboxPublishStatus publishStatus
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        SELECT oe
          FROM OutboxEventEntity oe
         WHERE oe.aggregateType = :aggregateType
           AND oe.aggregateId = :aggregateId
           AND oe.publishStatus = :publishStatus
         ORDER BY oe.id ASC
        """)
    List<OutboxEventEntity> findByAggregateTypeAndAggregateIdAndPublishStatusOrderByIdAscForUpdate(
        @Param("aggregateType") String aggregateType,
        @Param("aggregateId") Long aggregateId,
        @Param("publishStatus") OutboxPublishStatus publishStatus
    );
}
