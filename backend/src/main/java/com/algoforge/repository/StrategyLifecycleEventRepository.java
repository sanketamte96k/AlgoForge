package com.algoforge.repository;

import com.algoforge.entity.StrategyLifecycleEventEntity;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StrategyLifecycleEventRepository extends JpaRepository<StrategyLifecycleEventEntity, Long> {

    Optional<StrategyLifecycleEventEntity> findByExternalUuid(UUID externalUuid);

    List<StrategyLifecycleEventEntity> findByStrategyVersion_IdOrderByOccurredAtUtcDesc(Long strategyVersionId);

    Page<StrategyLifecycleEventEntity> findByStrategyVersion_IdOrderByOccurredAtUtcDescIdDesc(
        Long strategyVersionId,
        Pageable pageable
    );

    Page<StrategyLifecycleEventEntity> findByStrategyVersion_Strategy_IdOrderByOccurredAtUtcDescIdDesc(
        Long strategyId,
        Pageable pageable
    );
}
