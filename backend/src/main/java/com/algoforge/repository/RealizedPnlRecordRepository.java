package com.algoforge.repository;

import com.algoforge.entity.RealizedPnlRecordEntity;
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

public interface RealizedPnlRecordRepository extends JpaRepository<RealizedPnlRecordEntity, Long> {

    Optional<RealizedPnlRecordEntity> findByExternalUuid(UUID externalUuid);

    Optional<RealizedPnlRecordEntity> findByIdempotencyKey(String idempotencyKey);

    /**
     * @deprecated Unbounded realized P&amp;L history; use
     *     {@link #findByPortfolio_IdAndInstrument_IdOrderByRealizedAtUtcDescIdDesc(Long, Long, Pageable)}
     *     or {@link #findSliceBeforeCursor(Long, Long, Instant, Long, Pageable)} instead.
     */
    @Deprecated(since = "16.4.1.2")
    List<RealizedPnlRecordEntity> findByPortfolio_IdAndInstrument_IdOrderByRealizedAtUtcDesc(
        Long portfolioId,
        Long instrumentId
    );

    Page<RealizedPnlRecordEntity> findByPortfolio_IdAndInstrument_IdOrderByRealizedAtUtcDescIdDesc(
        Long portfolioId,
        Long instrumentId,
        Pageable pageable
    );

    @Query("""
        SELECT rp
          FROM RealizedPnlRecordEntity rp
         WHERE rp.portfolio.id = :portfolioId
           AND rp.instrument.id = :instrumentId
           AND (
               rp.realizedAtUtc < :cursorRealizedAtUtc
               OR (rp.realizedAtUtc = :cursorRealizedAtUtc AND rp.id < :cursorId)
           )
         ORDER BY rp.realizedAtUtc DESC, rp.id DESC
        """)
    Slice<RealizedPnlRecordEntity> findSliceBeforeCursor(
        @Param("portfolioId") Long portfolioId,
        @Param("instrumentId") Long instrumentId,
        @Param("cursorRealizedAtUtc") Instant cursorRealizedAtUtc,
        @Param("cursorId") Long cursorId,
        Pageable pageable
    );

    List<RealizedPnlRecordEntity> findByPosition_Id(Long positionId);

    Slice<RealizedPnlRecordEntity> findByPosition_IdOrderByRealizedAtUtcAscIdAsc(Long positionId, Pageable pageable);

    List<RealizedPnlRecordEntity> findByPaperPosition_Id(Long paperPositionId);

    Slice<RealizedPnlRecordEntity> findByPaperPosition_IdOrderByRealizedAtUtcAscIdAsc(
        Long paperPositionId,
        Pageable pageable
    );
}
