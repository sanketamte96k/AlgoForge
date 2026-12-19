package com.algoforge.repository;

import com.algoforge.entity.PaperOrderEntity;
import com.algoforge.enums.OrderStatus;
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

public interface PaperOrderRepository extends JpaRepository<PaperOrderEntity, Long> {

    Optional<PaperOrderEntity> findByExternalUuid(UUID externalUuid);

    @Query("SELECT po.paperTradingSession.portfolio.id FROM PaperOrderEntity po WHERE po.externalUuid = :externalUuid")
    Optional<Long> findPortfolioIdByExternalUuid(@Param("externalUuid") UUID externalUuid);

    @Query("SELECT po.paperTradingSession.id FROM PaperOrderEntity po WHERE po.externalUuid = :externalUuid")
    Optional<Long> findSessionIdByExternalUuid(@Param("externalUuid") UUID externalUuid);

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

    /**
     * @deprecated Unbounded session order read; use
     *     {@link #findByPaperTradingSession_IdAndStatusOrderByCreatedAtUtcDescIdDesc(Long, OrderStatus, Pageable)} instead.
     */
    @Deprecated(since = "16.4.1.2")
    List<PaperOrderEntity> findByPaperTradingSession_IdAndStatusOrderByCreatedAtUtcDesc(
        Long paperTradingSessionId,
        OrderStatus status
    );

    Page<PaperOrderEntity> findByPaperTradingSession_IdAndStatusOrderByCreatedAtUtcDescIdDesc(
        Long paperTradingSessionId,
        OrderStatus status,
        Pageable pageable
    );

    List<PaperOrderEntity> findByCorrelationId(String correlationId);

    Slice<PaperOrderEntity> findByCorrelationIdOrderByIdAsc(String correlationId, Pageable pageable);

    long countByPaperTradingSession_Portfolio_IdAndStatusIn(Long portfolioId, Collection<OrderStatus> statuses);

    Page<PaperOrderEntity> findByPaperTradingSession_Portfolio_IdOrderByCreatedAtUtcDescIdDesc(
        Long portfolioId,
        Pageable pageable
    );

    Page<PaperOrderEntity> findByPaperTradingSession_Portfolio_IdAndStatusInOrderByCreatedAtUtcDescIdDesc(
        Long portfolioId,
        Collection<OrderStatus> statuses,
        Pageable pageable
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT po FROM PaperOrderEntity po WHERE po.paperTradingSession.id = :sessionId AND po.status IN :statuses ORDER BY po.id ASC")
    List<PaperOrderEntity> findBySessionIdAndStatusInForUpdate(
        @Param("sessionId") Long sessionId,
        @Param("statuses") Collection<OrderStatus> statuses,
        Pageable pageable
    );

    Slice<PaperOrderEntity> findByPaperTradingSession_Portfolio_IdAndStatusInAndIdGreaterThanOrderByIdAsc(
        Long portfolioId,
        Collection<OrderStatus> statuses,
        Long afterId,
        Pageable pageable
    );

    Slice<PaperOrderEntity> findByPaperTradingSession_IdAndStatusInAndIdGreaterThanOrderByIdAsc(
        Long sessionId,
        Collection<OrderStatus> statuses,
        Long afterId,
        Pageable pageable
    );

    Slice<PaperOrderEntity> findByPaperTradingSession_Portfolio_IdAndIdGreaterThanOrderByIdAsc(
        Long portfolioId,
        Long afterId,
        Pageable pageable
    );

    @Query("SELECT COUNT(po) FROM PaperOrderEntity po WHERE po.paperTradingSession.portfolio.id = :portfolioId")
    long countByPortfolio(@Param("portfolioId") Long portfolioId);

    @Query("SELECT COALESCE(MAX(po.id), 0) FROM PaperOrderEntity po WHERE po.paperTradingSession.portfolio.id = :portfolioId")
    long findMaxIdByPortfolio(@Param("portfolioId") Long portfolioId);

    @Query("SELECT COALESCE(SUM(po.version), 0) FROM PaperOrderEntity po WHERE po.paperTradingSession.portfolio.id = :portfolioId")
    long findVersionSumByPortfolio(@Param("portfolioId") Long portfolioId);

    boolean existsByPaperTradingSession_Portfolio_IdAndUpdatedAtUtcAfter(Long portfolioId, java.time.Instant afterUtc);
}
