package com.algoforge.repository;

import com.algoforge.entity.StrategyTimeframeEntity;
import com.algoforge.enums.StrategyTimeframe;
import com.algoforge.enums.TimeframeRole;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StrategyTimeframeRepository extends JpaRepository<StrategyTimeframeEntity, Long> {

    List<StrategyTimeframeEntity> findByStrategyVersion_Id(Long strategyVersionId);

    List<StrategyTimeframeEntity> findByStrategyVersion_IdOrderByTimeframeAscTfRoleAscIdAsc(Long strategyVersionId);

    Optional<StrategyTimeframeEntity> findByStrategyVersion_IdAndTimeframeAndTfRole(
        Long strategyVersionId,
        StrategyTimeframe timeframe,
        TimeframeRole tfRole
    );
}
