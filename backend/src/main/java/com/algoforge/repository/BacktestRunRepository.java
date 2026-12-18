package com.algoforge.repository;

import com.algoforge.entity.BacktestRunEntity;
import com.algoforge.enums.BacktestStatus;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BacktestRunRepository extends JpaRepository<BacktestRunEntity, Long> {

    Optional<BacktestRunEntity> findByExternalUuid(UUID externalUuid);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM BacktestRunEntity r WHERE r.externalUuid = :externalUuid")
    Optional<BacktestRunEntity> findByExternalUuidForUpdate(@Param("externalUuid") UUID externalUuid);

    Optional<BacktestRunEntity> findByCorrelationId(String correlationId);

    Optional<BacktestRunEntity> findByRequestedBy_IdAndIdempotencyKey(Long requestedByUserId, String idempotencyKey);

    List<BacktestRunEntity> findByStrategyVersion_IdAndStatusOrderByCreatedAtUtcDesc(
        Long strategyVersionId,
        BacktestStatus status
    );

    Page<BacktestRunEntity> findByStrategyVersion_IdAndStatusOrderByCreatedAtUtcDescIdDesc(
        Long strategyVersionId,
        BacktestStatus status,
        Pageable pageable
    );

    List<BacktestRunEntity> findByRequestedBy_Id(Long requestedByUserId);

    Page<BacktestRunEntity> findByRequestedBy_IdOrderByCreatedAtUtcDescIdDesc(
        Long requestedByUserId,
        Pageable pageable
    );

    @Query(
        value = """
            SELECT r
              FROM BacktestRunEntity r
              JOIN FETCH r.strategyVersion sv
              JOIN FETCH sv.strategy s
              JOIN FETCH r.requestedBy u
             WHERE (:strategyVersionId IS NULL OR sv.id = :strategyVersionId)
               AND (:status IS NULL OR r.status = :status)
             ORDER BY r.createdAtUtc DESC, r.id DESC
            """,
        countQuery = """
            SELECT COUNT(r)
              FROM BacktestRunEntity r
             WHERE (:strategyVersionId IS NULL OR r.strategyVersion.id = :strategyVersionId)
               AND (:status IS NULL OR r.status = :status)
            """
    )
    Page<BacktestRunEntity> findFilteredRuns(
        @Param("strategyVersionId") Long strategyVersionId,
        @Param("status") BacktestStatus status,
        Pageable pageable
    );
}
