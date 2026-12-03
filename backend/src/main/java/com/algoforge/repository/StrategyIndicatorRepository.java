package com.algoforge.repository;

import com.algoforge.entity.StrategyIndicatorEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StrategyIndicatorRepository extends JpaRepository<StrategyIndicatorEntity, Long> {

    Optional<StrategyIndicatorEntity> findByStrategyVersion_IdAndIndicatorAlias(
        Long strategyVersionId,
        String indicatorAlias
    );

    boolean existsByStrategyVersion_IdAndIndicatorAlias(Long strategyVersionId, String indicatorAlias);

    List<StrategyIndicatorEntity> findByStrategyTimeframe_Id(Long strategyTimeframeId);

    List<StrategyIndicatorEntity> findByStrategyVersion_IdOrderByIndicatorAliasAscIdAsc(Long strategyVersionId);
}
