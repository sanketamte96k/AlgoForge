package com.algoforge.repository;

import com.algoforge.entity.PositionEventEntity;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PositionEventRepository extends JpaRepository<PositionEventEntity, Long> {

    Optional<PositionEventEntity> findByExternalUuid(UUID externalUuid);

    /**
     * @deprecated Unbounded position event scan; use
     *     {@link #findByPosition_IdOrderByOccurredAtUtcDescIdDesc(Long, Pageable)}
     *     or {@link #findSliceBeforeCursor(Long, Instant, Long, Pageable)} instead.
     */
    @Deprecated(since = "16.4.1.2")
    List<PositionEventEntity> findByPosition_IdOrderByOccurredAtUtcDesc(Long positionId);

    Slice<PositionEventEntity> findByPosition_IdOrderByOccurredAtUtcDescIdDesc(Long positionId, Pageable pageable);

    @Query("""
        SELECT pe
          FROM PositionEventEntity pe
         WHERE pe.position.id = :positionId
           AND (
               pe.occurredAtUtc < :cursorOccurredAtUtc
               OR (pe.occurredAtUtc = :cursorOccurredAtUtc AND pe.id < :cursorId)
           )
         ORDER BY pe.occurredAtUtc DESC, pe.id DESC
        """)
    Slice<PositionEventEntity> findSliceBeforeCursor(
        @Param("positionId") Long positionId,
        @Param("cursorOccurredAtUtc") Instant cursorOccurredAtUtc,
        @Param("cursorId") Long cursorId,
        Pageable pageable
    );

    /**
     * @deprecated Unbounded order event scan; use
     *     {@link #findByOrder_IdOrderByOccurredAtUtcDescIdDesc(Long, Pageable)} instead.
     */
    @Deprecated(since = "16.4.1.2")
    List<PositionEventEntity> findByOrder_Id(Long orderId);

    Slice<PositionEventEntity> findByOrder_IdOrderByOccurredAtUtcDescIdDesc(Long orderId, Pageable pageable);
}
