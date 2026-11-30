package com.algoforge.repository;

import com.algoforge.entity.TradeTransactionEntity;
import com.algoforge.enums.TradeTransactionCategory;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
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

    List<TradeTransactionEntity> findByPortfolio_IdOrderByOccurredAtUtcDesc(Long portfolioId);

    List<TradeTransactionEntity> findByPosition_IdAndTxCategory(Long positionId, TradeTransactionCategory txCategory);
}
