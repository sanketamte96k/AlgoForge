package com.algoforge.repository;

import com.algoforge.entity.MarginSnapshotEntity;
import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MarginSnapshotRepository extends JpaRepository<MarginSnapshotEntity, Long> {

    /**
     * @deprecated Unbounded margin snapshot series; use
     *     {@link #findByPortfolio_IdOrderByCapturedAtUtcDescIdDesc(Long, Pageable)}
     *     or {@link #findSliceBeforeCursor(Long, Instant, Long, Pageable)} instead.
     */
    @Deprecated(since = "16.4.1.2")
    List<MarginSnapshotEntity> findByPortfolio_IdOrderByCapturedAtUtcDesc(Long portfolioId);

    Slice<MarginSnapshotEntity> findByPortfolio_IdOrderByCapturedAtUtcDescIdDesc(Long portfolioId, Pageable pageable);

    @Query("""
        SELECT ms
          FROM MarginSnapshotEntity ms
         WHERE ms.portfolio.id = :portfolioId
           AND (
               ms.capturedAtUtc < :cursorCapturedAtUtc
               OR (ms.capturedAtUtc = :cursorCapturedAtUtc AND ms.id < :cursorId)
           )
         ORDER BY ms.capturedAtUtc DESC, ms.id DESC
        """)
    Slice<MarginSnapshotEntity> findSliceBeforeCursor(
        @Param("portfolioId") Long portfolioId,
        @Param("cursorCapturedAtUtc") Instant cursorCapturedAtUtc,
        @Param("cursorId") Long cursorId,
        Pageable pageable
    );
}
