package com.algoforge.repository;

import com.algoforge.entity.FeeRecordEntity;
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

public interface FeeRecordRepository extends JpaRepository<FeeRecordEntity, Long> {

    Optional<FeeRecordEntity> findByExternalUuid(UUID externalUuid);

    Optional<FeeRecordEntity> findByIdempotencyKey(String idempotencyKey);

    /**
     * @deprecated Unbounded fee history; use
     *     {@link #findByPortfolio_IdOrderByChargedAtUtcDescIdDesc(Long, Pageable)}
     *     or {@link #findSliceBeforeCursor(Long, Instant, Long, Pageable)} instead.
     */
    @Deprecated(since = "16.4.1.2")
    List<FeeRecordEntity> findByPortfolio_IdOrderByChargedAtUtcDesc(Long portfolioId);

    Page<FeeRecordEntity> findByPortfolio_IdOrderByChargedAtUtcDescIdDesc(Long portfolioId, Pageable pageable);

    @Query("""
        SELECT fr
          FROM FeeRecordEntity fr
         WHERE fr.portfolio.id = :portfolioId
           AND (
               fr.chargedAtUtc < :cursorChargedAtUtc
               OR (fr.chargedAtUtc = :cursorChargedAtUtc AND fr.id < :cursorId)
           )
         ORDER BY fr.chargedAtUtc DESC, fr.id DESC
        """)
    Slice<FeeRecordEntity> findSliceBeforeCursor(
        @Param("portfolioId") Long portfolioId,
        @Param("cursorChargedAtUtc") Instant cursorChargedAtUtc,
        @Param("cursorId") Long cursorId,
        Pageable pageable
    );

    List<FeeRecordEntity> findByOrder_Id(Long orderId);

    Slice<FeeRecordEntity> findByOrder_IdOrderByIdAsc(Long orderId, Pageable pageable);

    List<FeeRecordEntity> findByPaperOrder_Id(Long paperOrderId);

    Slice<FeeRecordEntity> findByPaperOrder_IdOrderByIdAsc(Long paperOrderId, Pageable pageable);
}
