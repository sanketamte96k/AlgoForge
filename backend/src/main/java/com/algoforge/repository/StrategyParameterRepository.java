package com.algoforge.repository;

import com.algoforge.entity.StrategyParameterEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StrategyParameterRepository extends JpaRepository<StrategyParameterEntity, Long> {

    List<StrategyParameterEntity> findByStrategyVersion_Id(Long strategyVersionId);

    List<StrategyParameterEntity> findByStrategyVersion_IdOrderByParamKeyAscIdAsc(Long strategyVersionId);

    Optional<StrategyParameterEntity> findByStrategyVersion_IdAndParamKey(
        Long strategyVersionId,
        String paramKey
    );
}
