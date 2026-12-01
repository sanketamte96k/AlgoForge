package com.algoforge.repository;

import com.algoforge.entity.TradeTransactionEntity;
import com.algoforge.enums.TradeTransactionCategory;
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

public interface TradeTransactionRepository extends JpaRepository<TradeTransactionEntity, Long> {

    Optional<TradeTransactionEntity> findByExternalUuid(UUID externalUuid);

    Optional<TradeTransactionEntity> findByIdempotencyKey(String idempotencyKey);

    Optional<TradeTransactionEntity> findByReversalOfTx_Id(Long reversalOfTxId);

    boolean existsByReversalOfTx_Id(Long reversalOfTxId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT tt FROM TradeTransactionEntity tt WHERE tt.id = :id")
    Optional<TradeTransactionEntity> findByIdForUpdate(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT tt FROM TradeTransactionEntity tt WHERE tt.externalUuid = :externalUuid")
    Optional<TradeTransactionEntity> findByExternalUuidForUpdate(@Param("externalUuid") UUID externalUuid);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT tt FROM TradeTransactionEntity tt WHERE tt.id IN :ids ORDER BY tt.id ASC")
    List<TradeTransactionEntity> findAllByIdInForUpdateOrderByIdAsc(@Param("ids") Collection<Long> ids);

    /**
     * @deprecated Unbounded live trade ledger read; use
     *     {@link #findByPortfolio_IdOrderByOccurredAtUtcDescIdDesc(Long, Pageable)}
     *     or {@link #findSliceBeforeCursor(Long, Instant, Long, Pageable)} instead.
     */
    @Deprecated(since = "16.4.1.2")
    List<TradeTransactionEntity> findByPortfolio_IdOrderByOccurredAtUtcDesc(Long portfolioId);

    Page<TradeTransactionEntity> findByPortfolio_IdOrderByOccurredAtUtcDescIdDesc(Long portfolioId, Pageable pageable);

    @Query("""
        SELECT tt
          FROM TradeTransactionEntity tt
         WHERE tt.portfolio.id = :portfolioId
           AND (
               tt.occurredAtUtc < :cursorOccurredAtUtc
               OR (tt.occurredAtUtc = :cursorOccurredAtUtc AND tt.id < :cursorId)
           )
         ORDER BY tt.occurredAtUtc DESC, tt.id DESC
        """)
    Slice<TradeTransactionEntity> findSliceBeforeCursor(
        @Param("portfolioId") Long portfolioId,
        @Param("cursorOccurredAtUtc") Instant cursorOccurredAtUtc,
        @Param("cursorId") Long cursorId,
        Pageable pageable
    );

    List<TradeTransactionEntity> findByPosition_IdAndTxCategory(Long positionId, TradeTransactionCategory txCategory);

    Slice<TradeTransactionEntity> findByPosition_IdAndTxCategoryOrderByOccurredAtUtcAscIdAsc(
        Long positionId,
        TradeTransactionCategory txCategory,
        Pageable pageable
    );
}
