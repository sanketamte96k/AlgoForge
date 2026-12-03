package com.algoforge.repository;

import com.algoforge.entity.OrderEntity;
import com.algoforge.enums.LiveOrderStatus;
import jakarta.persistence.LockModeType;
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

public interface OrderRepository extends JpaRepository<OrderEntity, Long> {

    Optional<OrderEntity> findByExternalUuid(UUID externalUuid);

    Optional<OrderEntity> findByClientOrderId(String clientOrderId);

    Optional<OrderEntity> findByIdempotencyKey(String idempotencyKey);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM OrderEntity o WHERE o.id = :id")
    Optional<OrderEntity> findByIdForUpdate(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM OrderEntity o WHERE o.externalUuid = :externalUuid")
    Optional<OrderEntity> findByExternalUuidForUpdate(@Param("externalUuid") UUID externalUuid);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM OrderEntity o WHERE o.clientOrderId = :clientOrderId")
    Optional<OrderEntity> findByClientOrderIdForUpdate(@Param("clientOrderId") String clientOrderId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM OrderEntity o WHERE o.idempotencyKey = :idempotencyKey")
    Optional<OrderEntity> findByIdempotencyKeyForUpdate(@Param("idempotencyKey") String idempotencyKey);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM OrderEntity o WHERE o.status = :status ORDER BY o.createdAtUtc ASC, o.id ASC")
    List<OrderEntity> findByStatusForUpdate(@Param("status") LiveOrderStatus status, Pageable pageable);

    /**
     * @deprecated Unbounded order history by status; use
     *     {@link #findByStatusOrderByCreatedAtUtcDescIdDesc(LiveOrderStatus, Pageable)} instead.
     */
    @Deprecated(since = "16.4.1.2")
    List<OrderEntity> findByStatusOrderByCreatedAtUtcDesc(LiveOrderStatus status);

    Page<OrderEntity> findByStatusOrderByCreatedAtUtcDescIdDesc(LiveOrderStatus status, Pageable pageable);

    List<OrderEntity> findByExchangeAccount_IdAndInstrument_IdAndStatus(
        Long exchangeAccountId,
        Long instrumentId,
        LiveOrderStatus status
    );

    Slice<OrderEntity> findByExchangeAccount_IdAndInstrument_IdAndStatusOrderByIdDesc(
        Long exchangeAccountId,
        Long instrumentId,
        LiveOrderStatus status,
        Pageable pageable
    );

    List<OrderEntity> findByCorrelationId(String correlationId);

    Slice<OrderEntity> findByCorrelationIdOrderByIdAsc(String correlationId, Pageable pageable);

    @Query("SELECT COUNT(o) FROM OrderEntity o WHERE o.tradingSession.portfolio.id = :portfolioId AND o.status IN :statuses")
    long countByPortfolioIdAndStatusIn(@Param("portfolioId") Long portfolioId, @Param("statuses") Collection<LiveOrderStatus> statuses);
}
