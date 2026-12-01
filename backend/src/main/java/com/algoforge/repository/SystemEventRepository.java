package com.algoforge.repository;

import com.algoforge.entity.SystemEventEntity;
import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SystemEventRepository extends JpaRepository<SystemEventEntity, Long> {

    /**
     * @deprecated Unbounded system log history; use
     *     {@link #findByServiceNameOrderByOccurredAtUtcDescIdDesc(String, Pageable)}
     *     or {@link #findSliceByServiceBeforeCursor(String, Instant, Long, Pageable)} instead.
     */
    @Deprecated(since = "16.4.1.2")
    List<SystemEventEntity> findByServiceNameOrderByOccurredAtUtcDesc(String serviceName);

    Slice<SystemEventEntity> findByServiceNameOrderByOccurredAtUtcDescIdDesc(String serviceName, Pageable pageable);

    @Query("""
        SELECT se
          FROM SystemEventEntity se
         WHERE se.serviceName = :serviceName
           AND (
               se.occurredAtUtc < :cursorOccurredAtUtc
               OR (se.occurredAtUtc = :cursorOccurredAtUtc AND se.id < :cursorId)
           )
         ORDER BY se.occurredAtUtc DESC, se.id DESC
        """)
    Slice<SystemEventEntity> findSliceByServiceBeforeCursor(
        @Param("serviceName") String serviceName,
        @Param("cursorOccurredAtUtc") Instant cursorOccurredAtUtc,
        @Param("cursorId") Long cursorId,
        Pageable pageable
    );

    List<SystemEventEntity> findByCorrelationId(String correlationId);

    Slice<SystemEventEntity> findByCorrelationIdOrderByIdAsc(String correlationId, Pageable pageable);
}
