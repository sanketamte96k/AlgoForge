package com.algoforge.repository;

import com.algoforge.entity.ExternalStrategyMetadataEntity;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ExternalStrategyMetadataRepository extends JpaRepository<ExternalStrategyMetadataEntity, Long> {

    Optional<ExternalStrategyMetadataEntity> findByStrategy_Id(Long strategyId);

    List<ExternalStrategyMetadataEntity> findByStrategy_IdIn(Collection<Long> strategyIds);
}
