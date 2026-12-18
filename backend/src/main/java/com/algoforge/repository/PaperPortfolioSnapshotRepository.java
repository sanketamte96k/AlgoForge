package com.algoforge.repository;

import com.algoforge.entity.PaperPortfolioSnapshotEntity;
import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PaperPortfolioSnapshotRepository extends JpaRepository<PaperPortfolioSnapshotEntity, Long> {

    /**
     * @deprecated Unbounded paper snapshot history; use
     *     {@link #findByPortfolio_IdOrderByCapturedAtUtcDescIdDesc(Long, Pageable)}
     *     or {@link #findSliceBeforeCursor(Long, Instant, Long, Pageable)} instead.
     */
    @Deprecated(since = "16.4.1.2")
    List<PaperPortfolioSnapshotEntity> findByPortfolio_IdOrderByCapturedAtUtcDesc(Long portfolioId);

    Slice<PaperPortfolioSnapshotEntity> findByPortfolio_IdOrderByCapturedAtUtcDescIdDesc(
        Long portfolioId,
        Pageable pageable
    );

    @Query("""
        SELECT pps
          FROM PaperPortfolioSnapshotEntity pps
         WHERE pps.portfolio.id = :portfolioId
           AND (
               pps.capturedAtUtc < :cursorCapturedAtUtc
               OR (pps.capturedAtUtc = :cursorCapturedAtUtc AND pps.id < :cursorId)
           )
         ORDER BY pps.capturedAtUtc DESC, pps.id DESC
        """)
    Slice<PaperPortfolioSnapshotEntity> findSliceBeforeCursor(
        @Param("portfolioId") Long portfolioId,
        @Param("cursorCapturedAtUtc") Instant cursorCapturedAtUtc,
        @Param("cursorId") Long cursorId,
        Pageable pageable
    );

    Slice<PaperPortfolioSnapshotEntity> findByPortfolio_IdOrderByCapturedAtUtcAscIdAsc(
        Long portfolioId,
        Pageable pageable
    );

    @Query("""
        SELECT pps
          FROM PaperPortfolioSnapshotEntity pps
         WHERE pps.portfolio.id = :portfolioId
           AND (
               pps.capturedAtUtc > :cursorCapturedAtUtc
               OR (pps.capturedAtUtc = :cursorCapturedAtUtc AND pps.id > :cursorId)
           )
         ORDER BY pps.capturedAtUtc ASC, pps.id ASC
        """)
    Slice<PaperPortfolioSnapshotEntity> findSliceAfterCursor(
        @Param("portfolioId") Long portfolioId,
        @Param("cursorCapturedAtUtc") Instant cursorCapturedAtUtc,
        @Param("cursorId") Long cursorId,
        Pageable pageable
    );

    /**
     * @deprecated Unbounded session snapshot history; use
     *     {@link #findByPaperTradingSession_IdOrderByCapturedAtUtcDescIdDesc(Long, Pageable)} instead.
     */
    @Deprecated(since = "16.4.1.2")
    List<PaperPortfolioSnapshotEntity> findByPaperTradingSession_Id(Long paperTradingSessionId);

    Slice<PaperPortfolioSnapshotEntity> findByPaperTradingSession_IdOrderByCapturedAtUtcDescIdDesc(
        Long paperTradingSessionId,
        Pageable pageable
    );

    boolean existsByPortfolio_Id(Long portfolioId);
}
