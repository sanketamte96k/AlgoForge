package com.algoforge.repository;

import com.algoforge.entity.RiskViolationEntity;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RiskViolationRepository extends JpaRepository<RiskViolationEntity, Long> {

    List<RiskViolationEntity> findByRiskEvent_Id(Long riskEventId);

    List<RiskViolationEntity> findByRuleCodeAndRiskEvent_Id(String ruleCode, Long riskEventId);

    List<RiskViolationEntity> findByStrategyVersion_Id(Long strategyVersionId);
}
