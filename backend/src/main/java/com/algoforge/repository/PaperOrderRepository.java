package com.algoforge.repository;

import com.algoforge.entity.PaperOrderEntity;
import com.algoforge.enums.OrderStatus;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PaperOrderRepository extends JpaRepository<PaperOrderEntity, Long> {

    Optional<PaperOrderEntity> findByExternalUuid(UUID externalUuid);

    Optional<PaperOrderEntity> findByClientOrderId(String clientOrderId);

    Optional<PaperOrderEntity> findByIdempotencyKey(String idempotencyKey);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT po FROM PaperOrderEntity po WHERE po.id = :id")
    Optional<PaperOrderEntity> findByIdForUpdate(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT po FROM PaperOrderEntity po WHERE po.externalUuid = :externalUuid")
    Optional<PaperOrderEntity> findByExternalUuidForUpdate(@Param("externalUuid") UUID externalUuid);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT po FROM PaperOrderEntity po WHERE po.clientOrderId = :clientOrderId")
    Optional<PaperOrderEntity> findByClientOrderIdForUpdate(@Param("clientOrderId") String clientOrderId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT po FROM PaperOrderEntity po WHERE po.idempotencyKey = :idempotencyKey")
    Optional<PaperOrderEntity> findByIdempotencyKeyForUpdate(@Param("idempotencyKey") String idempotencyKey);

    List<PaperOrderEntity> findByPaperTradingSession_IdAndStatusOrderByCreatedAtUtcDesc(
        Long paperTradingSessionId,
        OrderStatus status
    );

    List<PaperOrderEntity> findByCorrelationId(String correlationId);
}
