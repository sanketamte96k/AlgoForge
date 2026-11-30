package com.algoforge.repository;

import com.algoforge.entity.StrategyDeploymentAuditEntity;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StrategyDeploymentAuditRepository extends JpaRepository<StrategyDeploymentAuditEntity, Long> {

    Optional<StrategyDeploymentAuditEntity> findByExternalUuid(UUID externalUuid);

    List<StrategyDeploymentAuditEntity> findByStrategyVersion_IdOrderByOccurredAtUtcDesc(Long strategyVersionId);

    List<StrategyDeploymentAuditEntity> findByStrategyDeploymentRecord_Id(Long strategyDeploymentRecordId);

    List<StrategyDeploymentAuditEntity> findByActorUser_Id(Long actorUserId);
}
