package com.algoforge.repository;

import com.algoforge.entity.PaperTransactionEntity;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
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

    List<PaperTransactionEntity> findByPortfolio_IdOrderByOccurredAtUtcDesc(Long portfolioId);

    List<PaperTransactionEntity> findByPaperTradingSession_Id(Long paperTradingSessionId);
}
