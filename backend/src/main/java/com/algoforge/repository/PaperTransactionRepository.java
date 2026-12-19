package com.algoforge.repository;

import com.algoforge.entity.PaperTransactionEntity;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PaperTransactionRepository extends JpaRepository<PaperTransactionEntity, Long> {

    Optional<PaperTransactionEntity> findByExternalUuid(UUID externalUuid);

    Optional<PaperTransactionEntity> findByIdempotencyKey(String idempotencyKey);

    Optional<PaperTransactionEntity> findByReversalOfTx_Id(Long reversalOfTxId);

    boolean existsByReversalOfTx_Id(Long reversalOfTxId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT ptx FROM PaperTransactionEntity ptx WHERE ptx.id = :id")
    Optional<PaperTransactionEntity> findByIdForUpdate(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT ptx FROM PaperTransactionEntity ptx WHERE ptx.externalUuid = :externalUuid")
    Optional<PaperTransactionEntity> findByExternalUuidForUpdate(@Param("externalUuid") UUID externalUuid);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT ptx FROM PaperTransactionEntity ptx WHERE ptx.id IN :ids ORDER BY ptx.id ASC")
    List<PaperTransactionEntity> findAllByIdInForUpdateOrderByIdAsc(@Param("ids") Collection<Long> ids);

    /**
     * @deprecated Unbounded paper ledger history; use
     *     {@link #findByPortfolio_IdOrderByOccurredAtUtcDescIdDesc(Long, Pageable)}
     *     or {@link #findSliceBeforeCursor(Long, Instant, Long, Pageable)} instead.
     */
    @Deprecated(since = "16.4.1.2")
    List<PaperTransactionEntity> findByPortfolio_IdOrderByOccurredAtUtcDesc(Long portfolioId);

    Page<PaperTransactionEntity> findByPortfolio_IdOrderByOccurredAtUtcDescIdDesc(Long portfolioId, Pageable pageable);

    @Query("""
        SELECT ptx
          FROM PaperTransactionEntity ptx
         WHERE ptx.portfolio.id = :portfolioId
           AND (
               ptx.occurredAtUtc < :cursorOccurredAtUtc
               OR (ptx.occurredAtUtc = :cursorOccurredAtUtc AND ptx.id < :cursorId)
           )
         ORDER BY ptx.occurredAtUtc DESC, ptx.id DESC
        """)
    Slice<PaperTransactionEntity> findSliceBeforeCursor(
        @Param("portfolioId") Long portfolioId,
        @Param("cursorOccurredAtUtc") Instant cursorOccurredAtUtc,
        @Param("cursorId") Long cursorId,
        Pageable pageable
    );

    /**
     * @deprecated Unbounded paper session ledger read; use
     *     {@link #findByPaperTradingSession_IdOrderByOccurredAtUtcDescIdDesc(Long, Pageable)} instead.
     */
    @Deprecated(since = "16.4.1.2")
    List<PaperTransactionEntity> findByPaperTradingSession_Id(Long paperTradingSessionId);

    Slice<PaperTransactionEntity> findByPaperTradingSession_IdOrderByOccurredAtUtcDescIdDesc(
        Long paperTradingSessionId,
        Pageable pageable
    );

    Slice<PaperTransactionEntity> findByPortfolio_IdAndSettlementCurrencyAndIdGreaterThanOrderByIdAsc(
        Long portfolioId,
        String settlementCurrency,
        Long afterId,
        Pageable pageable
    );

    Slice<PaperTransactionEntity> findByPaperOrder_IdOrderByIdAsc(Long paperOrderId, Pageable pageable);

    boolean existsByPortfolio_Id(Long portfolioId);

    long countByPortfolio_Id(Long portfolioId);

    @Query("SELECT COALESCE(MAX(pt.id), 0) FROM PaperTransactionEntity pt WHERE pt.portfolio.id = :portfolioId")
    long findMaxIdByPortfolio(@Param("portfolioId") Long portfolioId);

    boolean existsByPortfolio_IdAndOccurredAtUtcAfter(Long portfolioId, Instant afterUtc);
}
