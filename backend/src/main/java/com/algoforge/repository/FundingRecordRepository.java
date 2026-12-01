package com.algoforge.repository;

import com.algoforge.entity.FundingRecordEntity;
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

public interface FundingRecordRepository extends JpaRepository<FundingRecordEntity, Long> {

    Optional<FundingRecordEntity> findByExternalUuid(UUID externalUuid);

    Optional<FundingRecordEntity> findByIdempotencyKey(String idempotencyKey);

    /**
     * @deprecated Unbounded funding settlement history; use
     *     {@link #findByPortfolio_IdAndInstrument_IdOrderBySettledAtUtcDescIdDesc(Long, Long, Pageable)}
     *     or {@link #findSliceBeforeCursor(Long, Long, Instant, Long, Pageable)} instead.
     */
    @Deprecated(since = "16.4.1.2")
    List<FundingRecordEntity> findByPortfolio_IdAndInstrument_IdOrderBySettledAtUtcDesc(
        Long portfolioId,
        Long instrumentId
    );

    Page<FundingRecordEntity> findByPortfolio_IdAndInstrument_IdOrderBySettledAtUtcDescIdDesc(
        Long portfolioId,
        Long instrumentId,
        Pageable pageable
    );

    @Query("""
        SELECT fr
          FROM FundingRecordEntity fr
         WHERE fr.portfolio.id = :portfolioId
           AND fr.instrument.id = :instrumentId
           AND (
               fr.settledAtUtc < :cursorSettledAtUtc
               OR (fr.settledAtUtc = :cursorSettledAtUtc AND fr.id < :cursorId)
           )
         ORDER BY fr.settledAtUtc DESC, fr.id DESC
        """)
    Slice<FundingRecordEntity> findSliceBeforeCursor(
        @Param("portfolioId") Long portfolioId,
        @Param("instrumentId") Long instrumentId,
        @Param("cursorSettledAtUtc") Instant cursorSettledAtUtc,
        @Param("cursorId") Long cursorId,
        Pageable pageable
    );

    List<FundingRecordEntity> findByPosition_Id(Long positionId);

    Slice<FundingRecordEntity> findByPosition_IdOrderBySettledAtUtcDescIdDesc(Long positionId, Pageable pageable);

    List<FundingRecordEntity> findByPaperPosition_Id(Long paperPositionId);

    Slice<FundingRecordEntity> findByPaperPosition_IdOrderBySettledAtUtcDescIdDesc(
        Long paperPositionId,
        Pageable pageable
    );
}
