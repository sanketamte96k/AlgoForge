package com.algoforge.repository;

import com.algoforge.entity.WalkForwardRunEntity;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WalkForwardRunRepository extends JpaRepository<WalkForwardRunEntity, Long> {

    Optional<WalkForwardRunEntity> findByExternalUuid(UUID externalUuid);

    List<WalkForwardRunEntity> findByStrategyVersion_IdOrderByCreatedAtUtcDesc(Long strategyVersionId);

    Page<WalkForwardRunEntity> findByStrategyVersion_IdOrderByCreatedAtUtcDescIdDesc(
        Long strategyVersionId,
        Pageable pageable
    );
}
