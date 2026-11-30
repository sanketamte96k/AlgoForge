package com.algoforge.repository;

import com.algoforge.entity.StrategyDeploymentRecordEntity;
import com.algoforge.enums.DeploymentStatus;
import com.algoforge.enums.DeploymentTargetMode;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StrategyDeploymentRecordRepository extends JpaRepository<StrategyDeploymentRecordEntity, Long> {

    Optional<StrategyDeploymentRecordEntity> findByExternalUuid(UUID externalUuid);

    List<StrategyDeploymentRecordEntity> findByTargetModeAndDeploymentStatusAndStrategyVersion_Id(
        DeploymentTargetMode targetMode,
        DeploymentStatus deploymentStatus,
        Long strategyVersionId
    );

    List<StrategyDeploymentRecordEntity> findByStrategyVersion_Id(Long strategyVersionId);

    List<StrategyDeploymentRecordEntity> findByExchangeAccount_Id(Long exchangeAccountId);
}
