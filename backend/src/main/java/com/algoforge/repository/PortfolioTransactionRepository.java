package com.algoforge.repository;

import com.algoforge.entity.PortfolioTransactionEntity;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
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

    List<PortfolioTransactionEntity> findByPortfolio_IdAndSettlementCurrencyOrderByOccurredAtUtcDesc(
        Long portfolioId,
        String settlementCurrency
    );

    List<PortfolioTransactionEntity> findByPortfolio_IdAndCountsTowardTradingPnlOrderByOccurredAtUtcAsc(
        Long portfolioId,
        Boolean countsTowardTradingPnl
    );
}
