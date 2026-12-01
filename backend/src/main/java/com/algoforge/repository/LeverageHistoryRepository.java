package com.algoforge.repository;

import com.algoforge.entity.LeverageHistoryEntity;
import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LeverageHistoryRepository extends JpaRepository<LeverageHistoryEntity, Long> {

    /**
     * @deprecated Unbounded leverage history; use
     *     {@link #findByPortfolio_IdOrderByRecordedAtUtcDescIdDesc(Long, Pageable)}
     *     or {@link #findSliceBeforeCursor(Long, Instant, Long, Pageable)} instead.
     */
    @Deprecated(since = "16.4.1.2")
    List<LeverageHistoryEntity> findByPortfolio_IdOrderByRecordedAtUtcDesc(Long portfolioId);

    Slice<LeverageHistoryEntity> findByPortfolio_IdOrderByRecordedAtUtcDescIdDesc(Long portfolioId, Pageable pageable);

    @Query("""
        SELECT lh
          FROM LeverageHistoryEntity lh
         WHERE lh.portfolio.id = :portfolioId
           AND (
               lh.recordedAtUtc < :cursorRecordedAtUtc
               OR (lh.recordedAtUtc = :cursorRecordedAtUtc AND lh.id < :cursorId)
           )
         ORDER BY lh.recordedAtUtc DESC, lh.id DESC
        """)
    Slice<LeverageHistoryEntity> findSliceBeforeCursor(
        @Param("portfolioId") Long portfolioId,
        @Param("cursorRecordedAtUtc") Instant cursorRecordedAtUtc,
        @Param("cursorId") Long cursorId,
        Pageable pageable
    );

    /**
     * @deprecated Unbounded instrument leverage history; use
     *     {@link #findByInstrument_IdOrderByRecordedAtUtcDescIdDesc(Long, Pageable)} instead.
     */
    @Deprecated(since = "16.4.1.2")
    List<LeverageHistoryEntity> findByInstrument_Id(Long instrumentId);

    Slice<LeverageHistoryEntity> findByInstrument_IdOrderByRecordedAtUtcDescIdDesc(
        Long instrumentId,
        Pageable pageable
    );

    List<LeverageHistoryEntity> findByPosition_Id(Long positionId);

    Slice<LeverageHistoryEntity> findByPosition_IdOrderByRecordedAtUtcDescIdDesc(Long positionId, Pageable pageable);

    List<LeverageHistoryEntity> findByPaperPosition_Id(Long paperPositionId);

    Slice<LeverageHistoryEntity> findByPaperPosition_IdOrderByRecordedAtUtcDescIdDesc(
        Long paperPositionId,
        Pageable pageable
    );
}
