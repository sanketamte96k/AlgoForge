package com.algoforge.repository;

import com.algoforge.entity.UnrealizedPnlSnapshotEntity;
import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UnrealizedPnlSnapshotRepository extends JpaRepository<UnrealizedPnlSnapshotEntity, Long> {

    /**
     * @deprecated Unbounded unrealized P&amp;L snapshot series; use
     *     {@link #findByPortfolio_IdOrderByCapturedAtUtcDescIdDesc(Long, Pageable)}
     *     or {@link #findSliceBeforeCursor(Long, Instant, Long, Pageable)} instead.
     */
    @Deprecated(since = "16.4.1.2")
    List<UnrealizedPnlSnapshotEntity> findByPortfolio_IdOrderByCapturedAtUtcDesc(Long portfolioId);

    Slice<UnrealizedPnlSnapshotEntity> findByPortfolio_IdOrderByCapturedAtUtcDescIdDesc(
        Long portfolioId,
        Pageable pageable
    );

    @Query("""
        SELECT ups
          FROM UnrealizedPnlSnapshotEntity ups
         WHERE ups.portfolio.id = :portfolioId
           AND (
               ups.capturedAtUtc < :cursorCapturedAtUtc
               OR (ups.capturedAtUtc = :cursorCapturedAtUtc AND ups.id < :cursorId)
           )
         ORDER BY ups.capturedAtUtc DESC, ups.id DESC
        """)
    Slice<UnrealizedPnlSnapshotEntity> findSliceBeforeCursor(
        @Param("portfolioId") Long portfolioId,
        @Param("cursorCapturedAtUtc") Instant cursorCapturedAtUtc,
        @Param("cursorId") Long cursorId,
        Pageable pageable
    );

    Slice<UnrealizedPnlSnapshotEntity> findByPortfolio_IdAndSettlementCurrencyAndCapturedAtUtcLessThanEqualOrderByCapturedAtUtcDescIdDesc(
        Long portfolioId,
        String settlementCurrency,
        Instant cutoffUtc,
        Pageable pageable
    );

    /**
     * @deprecated Unbounded position snapshot history; use
     *     {@link #findByPosition_IdOrderByCapturedAtUtcDescIdDesc(Long, Pageable)} instead.
     */
    @Deprecated(since = "16.4.1.2")
    List<UnrealizedPnlSnapshotEntity> findByPosition_Id(Long positionId);

    Slice<UnrealizedPnlSnapshotEntity> findByPosition_IdOrderByCapturedAtUtcDescIdDesc(
        Long positionId,
        Pageable pageable
    );

    /**
     * @deprecated Unbounded paper position snapshot history; use
     *     {@link #findByPaperPosition_IdOrderByCapturedAtUtcDescIdDesc(Long, Pageable)} instead.
     */
    @Deprecated(since = "16.4.1.2")
    List<UnrealizedPnlSnapshotEntity> findByPaperPosition_Id(Long paperPositionId);

    Slice<UnrealizedPnlSnapshotEntity> findByPaperPosition_IdOrderByCapturedAtUtcDescIdDesc(
        Long paperPositionId,
        Pageable pageable
    );
}
