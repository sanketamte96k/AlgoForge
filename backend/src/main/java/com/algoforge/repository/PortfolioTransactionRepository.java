package com.algoforge.repository;

import com.algoforge.entity.PortfolioTransactionEntity;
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

public interface PortfolioTransactionRepository extends JpaRepository<PortfolioTransactionEntity, Long> {

    Optional<PortfolioTransactionEntity> findByExternalUuid(UUID externalUuid);

    Optional<PortfolioTransactionEntity> findByIdempotencyKey(String idempotencyKey);

    Optional<PortfolioTransactionEntity> findByReversalOfTx_Id(Long reversalOfTxId);

    boolean existsByReversalOfTx_Id(Long reversalOfTxId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT pt FROM PortfolioTransactionEntity pt WHERE pt.id = :id")
    Optional<PortfolioTransactionEntity> findByIdForUpdate(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT pt FROM PortfolioTransactionEntity pt WHERE pt.externalUuid = :externalUuid")
    Optional<PortfolioTransactionEntity> findByExternalUuidForUpdate(@Param("externalUuid") UUID externalUuid);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT pt FROM PortfolioTransactionEntity pt WHERE pt.id IN :ids ORDER BY pt.id ASC")
    List<PortfolioTransactionEntity> findAllByIdInForUpdateOrderByIdAsc(@Param("ids") Collection<Long> ids);

    /**
     * @deprecated Unbounded ledger history read; use
     *     {@link #findByPortfolio_IdAndSettlementCurrencyOrderByOccurredAtUtcDescIdDesc(Long, String, Pageable)}
     *     or {@link #findSliceBeforeCursor(Long, String, Instant, Long, Pageable)} instead.
     */
    @Deprecated(since = "16.4.1.2")
    List<PortfolioTransactionEntity> findByPortfolio_IdAndSettlementCurrencyOrderByOccurredAtUtcDesc(
        Long portfolioId,
        String settlementCurrency
    );

    Page<PortfolioTransactionEntity> findByPortfolio_IdAndSettlementCurrencyOrderByOccurredAtUtcDescIdDesc(
        Long portfolioId,
        String settlementCurrency,
        Pageable pageable
    );

    @Query("""
        SELECT pt
          FROM PortfolioTransactionEntity pt
         WHERE pt.portfolio.id = :portfolioId
           AND pt.settlementCurrency = :settlementCurrency
           AND (
               pt.occurredAtUtc < :cursorOccurredAtUtc
               OR (pt.occurredAtUtc = :cursorOccurredAtUtc AND pt.id < :cursorId)
           )
         ORDER BY pt.occurredAtUtc DESC, pt.id DESC
        """)
    Slice<PortfolioTransactionEntity> findSliceBeforeCursor(
        @Param("portfolioId") Long portfolioId,
        @Param("settlementCurrency") String settlementCurrency,
        @Param("cursorOccurredAtUtc") Instant cursorOccurredAtUtc,
        @Param("cursorId") Long cursorId,
        Pageable pageable
    );

    /**
     * Complete reconciliation query intentionally retained unpaged for exact cumulative P&amp;L recalculation;
     * for large ledgers, stream sequentially via {@link #findByPortfolio_IdAndCountsTowardTradingPnlAndIdGreaterThanOrderByIdAsc(Long, Boolean, Long, Pageable)}.
     */
    List<PortfolioTransactionEntity> findByPortfolio_IdAndCountsTowardTradingPnlOrderByOccurredAtUtcAsc(
        Long portfolioId,
        Boolean countsTowardTradingPnl
    );

    Slice<PortfolioTransactionEntity> findByPortfolio_IdAndCountsTowardTradingPnlAndIdGreaterThanOrderByIdAsc(
        Long portfolioId,
        Boolean countsTowardTradingPnl,
        Long afterId,
        Pageable pageable
    );

    boolean existsByPortfolio_Id(Long portfolioId);

    Slice<PortfolioTransactionEntity> findByPortfolio_IdAndSettlementCurrencyAndIdGreaterThanOrderByIdAsc(
        Long portfolioId,
        String settlementCurrency,
        Long afterId,
        Pageable pageable
    );

    Slice<PortfolioTransactionEntity> findByPortfolio_IdAndSettlementCurrencyAndOccurredAtUtcGreaterThanEqualAndOccurredAtUtcLessThanAndIdGreaterThanOrderByIdAsc(
        Long portfolioId,
        String settlementCurrency,
        Instant fromInclusive,
        Instant toExclusive,
        Long afterId,
        Pageable pageable
    );

    Optional<PortfolioTransactionEntity> findTop1ByPortfolio_IdAndSettlementCurrencyAndOccurredAtUtcLessThanOrderByOccurredAtUtcDescIdDesc(
        Long portfolioId,
        String settlementCurrency,
        Instant beforeUtc
    );

    Slice<PortfolioTransactionEntity> findByPortfolio_IdAndIdGreaterThanOrderByIdAsc(
        Long portfolioId,
        Long afterId,
        Pageable pageable
    );

    long countByPortfolio_Id(Long portfolioId);

    @Query("SELECT COALESCE(MAX(t.id), 0) FROM PortfolioTransactionEntity t WHERE t.portfolio.id = :portfolioId")
    long findMaxIdByPortfolio(@Param("portfolioId") Long portfolioId);

    boolean existsByPortfolio_IdAndOccurredAtUtcAfter(Long portfolioId, Instant afterUtc);
}
