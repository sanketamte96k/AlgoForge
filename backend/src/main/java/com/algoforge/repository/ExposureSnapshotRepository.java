package com.algoforge.repository;

import com.algoforge.entity.ExposureSnapshotEntity;
import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ExposureSnapshotRepository extends JpaRepository<ExposureSnapshotEntity, Long> {

    /**
     * @deprecated Unbounded exposure snapshot history; use
     *     {@link #findByPortfolio_IdAndInstrument_IdOrderByCapturedAtUtcDescIdDesc(Long, Long, Pageable)}
     *     or {@link #findSliceBeforeCursor(Long, Long, Instant, Long, Pageable)} instead.
     */
    @Deprecated(since = "16.4.1.2")
    List<ExposureSnapshotEntity> findByPortfolio_IdAndInstrument_IdOrderByCapturedAtUtcDesc(
        Long portfolioId,
        Long instrumentId
    );

    Slice<ExposureSnapshotEntity> findByPortfolio_IdAndInstrument_IdOrderByCapturedAtUtcDescIdDesc(
        Long portfolioId,
        Long instrumentId,
        Pageable pageable
    );

    @Query("""
        SELECT es
          FROM ExposureSnapshotEntity es
         WHERE es.portfolio.id = :portfolioId
           AND es.instrument.id = :instrumentId
           AND (
               es.capturedAtUtc < :cursorCapturedAtUtc
               OR (es.capturedAtUtc = :cursorCapturedAtUtc AND es.id < :cursorId)
           )
         ORDER BY es.capturedAtUtc DESC, es.id DESC
        """)
    Slice<ExposureSnapshotEntity> findSliceBeforeCursor(
        @Param("portfolioId") Long portfolioId,
        @Param("instrumentId") Long instrumentId,
        @Param("cursorCapturedAtUtc") Instant cursorCapturedAtUtc,
        @Param("cursorId") Long cursorId,
        Pageable pageable
    );

    /**
     * @deprecated Unbounded portfolio exposure snapshot history; use
     *     {@link #findByPortfolio_IdOrderByCapturedAtUtcDescIdDesc(Long, Pageable)} instead.
     */
    @Deprecated(since = "16.4.1.2")
    List<ExposureSnapshotEntity> findByPortfolio_IdOrderByCapturedAtUtcDesc(Long portfolioId);

    Slice<ExposureSnapshotEntity> findByPortfolio_IdOrderByCapturedAtUtcDescIdDesc(Long portfolioId, Pageable pageable);
}
