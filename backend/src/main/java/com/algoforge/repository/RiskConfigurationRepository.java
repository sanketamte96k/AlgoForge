package com.algoforge.repository;

import com.algoforge.entity.RiskConfigurationEntity;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RiskConfigurationRepository extends JpaRepository<RiskConfigurationEntity, Long> {

    Optional<RiskConfigurationEntity> findByExternalUuid(UUID externalUuid);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT rc FROM RiskConfigurationEntity rc WHERE rc.externalUuid = :externalUuid")
    Optional<RiskConfigurationEntity> findByExternalUuidForUpdate(@Param("externalUuid") UUID externalUuid);

    Optional<RiskConfigurationEntity> findByRiskProfile_IdAndConfigVersion(Long riskProfileId, Integer configVersion);

    List<RiskConfigurationEntity> findByRiskProfile_IdAndIsActive(Long riskProfileId, Boolean isActive);

    Optional<RiskConfigurationEntity> findTop1ByRiskProfile_IdAndIsActiveTrueOrderByConfigVersionDesc(Long riskProfileId);

    Optional<RiskConfigurationEntity> findTop1ByRiskProfile_IdOrderByConfigVersionDesc(Long riskProfileId);

    Page<RiskConfigurationEntity> findByRiskProfile_IdOrderByConfigVersionDescIdDesc(Long riskProfileId, Pageable pageable);

    List<RiskConfigurationEntity> findByUpdatedByUser_Id(Long updatedByUserId);
}
