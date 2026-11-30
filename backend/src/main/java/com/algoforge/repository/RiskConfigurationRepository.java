package com.algoforge.repository;

import com.algoforge.entity.RiskConfigurationEntity;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RiskConfigurationRepository extends JpaRepository<RiskConfigurationEntity, Long> {

    Optional<RiskConfigurationEntity> findByExternalUuid(UUID externalUuid);

    Optional<RiskConfigurationEntity> findByRiskProfile_IdAndConfigVersion(Long riskProfileId, Integer configVersion);

    List<RiskConfigurationEntity> findByRiskProfile_IdAndIsActive(Long riskProfileId, Boolean isActive);

    List<RiskConfigurationEntity> findByUpdatedByUser_Id(Long updatedByUserId);
}
