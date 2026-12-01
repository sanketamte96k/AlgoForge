package com.algoforge.repository;

import com.algoforge.entity.StrategyDeploymentAuditEntity;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StrategyDeploymentAuditRepository extends JpaRepository<StrategyDeploymentAuditEntity, Long> {

    Optional<StrategyDeploymentAuditEntity> findByExternalUuid(UUID externalUuid);

    List<StrategyDeploymentAuditEntity> findByStrategyVersion_IdOrderByOccurredAtUtcDesc(Long strategyVersionId);

    Page<StrategyDeploymentAuditEntity> findByStrategyVersion_IdOrderByOccurredAtUtcDescIdDesc(
        Long strategyVersionId,
        Pageable pageable
    );

    List<StrategyDeploymentAuditEntity> findByStrategyDeploymentRecord_Id(Long strategyDeploymentRecordId);

    Slice<StrategyDeploymentAuditEntity> findByStrategyDeploymentRecord_IdOrderByOccurredAtUtcDescIdDesc(
        Long strategyDeploymentRecordId,
        Pageable pageable
    );

    List<StrategyDeploymentAuditEntity> findByActorUser_Id(Long actorUserId);

    Slice<StrategyDeploymentAuditEntity> findByActorUser_IdOrderByOccurredAtUtcDescIdDesc(
        Long actorUserId,
        Pageable pageable
    );
}
