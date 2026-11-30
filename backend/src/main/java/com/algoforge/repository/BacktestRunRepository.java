package com.algoforge.repository;

import com.algoforge.entity.BacktestRunEntity;
import com.algoforge.enums.BacktestStatus;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BacktestRunRepository extends JpaRepository<BacktestRunEntity, Long> {

    Optional<BacktestRunEntity> findByExternalUuid(UUID externalUuid);

    Optional<BacktestRunEntity> findByCorrelationId(String correlationId);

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
}
