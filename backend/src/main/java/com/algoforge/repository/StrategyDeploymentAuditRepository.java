package com.algoforge.repository;

import com.algoforge.entity.StrategyDeploymentAuditEntity;
import com.algoforge.enums.DeploymentAuditAction;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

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

    @Query("""
        SELECT sda
          FROM StrategyDeploymentAuditEntity sda
         WHERE (:strategyVersionId IS NULL OR sda.strategyVersion.id = :strategyVersionId)
           AND (:strategyDeploymentRecordId IS NULL OR sda.strategyDeploymentRecord.id = :strategyDeploymentRecordId)
           AND (:actorUserId IS NULL OR sda.actorUser.id = :actorUserId)
           AND (:auditAction IS NULL OR sda.auditAction = :auditAction)
           AND (:fromUtc IS NULL OR sda.occurredAtUtc >= :fromUtc)
           AND (:toUtc IS NULL OR sda.occurredAtUtc <= :toUtc)
         ORDER BY sda.occurredAtUtc DESC, sda.id DESC
        """)
    Page<StrategyDeploymentAuditEntity> findFilteredDeploymentAudits(
        @Param("strategyVersionId") Long strategyVersionId,
        @Param("strategyDeploymentRecordId") Long strategyDeploymentRecordId,
        @Param("actorUserId") Long actorUserId,
        @Param("auditAction") DeploymentAuditAction auditAction,
        @Param("fromUtc") Instant fromUtc,
        @Param("toUtc") Instant toUtc,
        Pageable pageable
    );
}
