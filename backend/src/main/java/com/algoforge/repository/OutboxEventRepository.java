package com.algoforge.repository;

import com.algoforge.entity.OutboxEventEntity;
import com.algoforge.enums.OutboxPublishStatus;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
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

    List<OutboxEventEntity> findByPublishStatusOrderByCreatedAtUtcAsc(OutboxPublishStatus publishStatus);

    List<OutboxEventEntity> findByCorrelationId(String correlationId);
}
