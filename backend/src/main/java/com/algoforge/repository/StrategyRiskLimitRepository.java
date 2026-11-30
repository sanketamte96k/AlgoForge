package com.algoforge.repository;

import com.algoforge.entity.StrategyRiskLimitEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StrategyRiskLimitRepository extends JpaRepository<StrategyRiskLimitEntity, Long> {

    Optional<StrategyRiskLimitEntity> findByRiskConfiguration_IdAndStrategyVersion_Id(
        Long riskConfigurationId,
        Long strategyVersionId
    );

    List<StrategyRiskLimitEntity> findByStrategyVersion_Id(Long strategyVersionId);
}
