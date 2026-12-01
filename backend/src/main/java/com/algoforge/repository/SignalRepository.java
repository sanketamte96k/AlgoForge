package com.algoforge.repository;

import com.algoforge.entity.SignalEntity;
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

public interface SignalRepository extends JpaRepository<SignalEntity, Long> {

    Optional<SignalEntity> findByExternalUuid(UUID externalUuid);

    Optional<SignalEntity> findByIdempotencyKey(String idempotencyKey);

    /**
     * @deprecated Unbounded signal history; use
     *     {@link #findByStrategyVersion_IdOrderByBarCloseTimeUtcDescIdDesc(Long, Pageable)}
     *     or {@link #findSliceBeforeCursor(Long, Instant, Long, Pageable)} instead.
     */
    @Deprecated(since = "16.4.1.2")
    List<SignalEntity> findByStrategyVersion_IdOrderByBarCloseTimeUtcDesc(Long strategyVersionId);

    Page<SignalEntity> findByStrategyVersion_IdOrderByBarCloseTimeUtcDescIdDesc(
        Long strategyVersionId,
        Pageable pageable
    );

    @Query("""
        SELECT s
          FROM SignalEntity s
         WHERE s.strategyVersion.id = :strategyVersionId
           AND (
               s.barCloseTimeUtc < :cursorBarCloseTimeUtc
               OR (s.barCloseTimeUtc = :cursorBarCloseTimeUtc AND s.id < :cursorId)
           )
         ORDER BY s.barCloseTimeUtc DESC, s.id DESC
        """)
    Slice<SignalEntity> findSliceBeforeCursor(
        @Param("strategyVersionId") Long strategyVersionId,
        @Param("cursorBarCloseTimeUtc") Instant cursorBarCloseTimeUtc,
        @Param("cursorId") Long cursorId,
        Pageable pageable
    );

    List<SignalEntity> findByCorrelationId(String correlationId);

    Slice<SignalEntity> findByCorrelationIdOrderByIdAsc(String correlationId, Pageable pageable);
}
