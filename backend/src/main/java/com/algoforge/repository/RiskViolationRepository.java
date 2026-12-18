package com.algoforge.repository;

import com.algoforge.entity.RiskViolationEntity;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RiskViolationRepository extends JpaRepository<RiskViolationEntity, Long> {

    List<RiskViolationEntity> findByRiskEvent_Id(Long riskEventId);

    Slice<RiskViolationEntity> findByRiskEvent_IdOrderByIdAsc(Long riskEventId, Pageable pageable);

    List<RiskViolationEntity> findByRuleCodeAndRiskEvent_Id(String ruleCode, Long riskEventId);

    /**
     * @deprecated Unbounded violation history by strategy version; use
     *     {@link #findByStrategyVersion_IdOrderByIdDesc(Long, Pageable)} instead.
     */
    @Deprecated(since = "16.4.1.2")
    List<RiskViolationEntity> findByStrategyVersion_Id(Long strategyVersionId);

    Slice<RiskViolationEntity> findByStrategyVersion_IdOrderByIdDesc(Long strategyVersionId, Pageable pageable);

    Slice<RiskViolationEntity> findByStrategyVersion_IdAndIdGreaterThanOrderByIdAsc(Long strategyVersionId, Long afterId, Pageable pageable);
}
