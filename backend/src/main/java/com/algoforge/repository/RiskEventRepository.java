package com.algoforge.repository;

import com.algoforge.entity.RiskEventEntity;
import com.algoforge.enums.RiskEventSeverity;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RiskEventRepository extends JpaRepository<RiskEventEntity, Long> {

    Optional<RiskEventEntity> findByExternalUuid(UUID externalUuid);

    List<RiskEventEntity> findByPortfolio_IdOrderByOccurredAtUtcDesc(Long portfolioId);

    List<RiskEventEntity> findBySeverityAndResolvedAtUtcIsNullOrderByOccurredAtUtcDesc(RiskEventSeverity severity);

    List<RiskEventEntity> findByRiskConfiguration_Id(Long riskConfigurationId);
}
