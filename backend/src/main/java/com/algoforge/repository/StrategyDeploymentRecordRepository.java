package com.algoforge.repository;

import com.algoforge.entity.StrategyDeploymentRecordEntity;
import com.algoforge.enums.DeploymentStatus;
import com.algoforge.enums.DeploymentTargetMode;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StrategyDeploymentRecordRepository extends JpaRepository<StrategyDeploymentRecordEntity, Long> {

    Optional<StrategyDeploymentRecordEntity> findByExternalUuid(UUID externalUuid);

    List<StrategyDeploymentRecordEntity> findByTargetModeAndDeploymentStatusAndStrategyVersion_Id(
        DeploymentTargetMode targetMode,
        DeploymentStatus deploymentStatus,
        Long strategyVersionId
    );

    Slice<StrategyDeploymentRecordEntity> findByTargetModeAndDeploymentStatusAndStrategyVersion_IdOrderByIdDesc(
        DeploymentTargetMode targetMode,
        DeploymentStatus deploymentStatus,
        Long strategyVersionId,
        Pageable pageable
    );

    List<StrategyDeploymentRecordEntity> findByStrategyVersion_Id(Long strategyVersionId);

    Page<StrategyDeploymentRecordEntity> findByStrategyVersion_IdOrderByCreatedAtUtcDescIdDesc(
        Long strategyVersionId,
        Pageable pageable
    );

    List<StrategyDeploymentRecordEntity> findByExchangeAccount_Id(Long exchangeAccountId);

    Slice<StrategyDeploymentRecordEntity> findByExchangeAccount_IdOrderByIdDesc(
        Long exchangeAccountId,
        Pageable pageable
    );
}
