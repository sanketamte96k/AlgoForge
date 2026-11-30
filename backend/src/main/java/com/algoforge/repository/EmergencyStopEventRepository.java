package com.algoforge.repository;

import com.algoforge.entity.EmergencyStopEventEntity;
import com.algoforge.enums.EmergencyStopScope;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EmergencyStopEventRepository extends JpaRepository<EmergencyStopEventEntity, Long> {

    Optional<EmergencyStopEventEntity> findByExternalUuid(UUID externalUuid);

    List<EmergencyStopEventEntity> findByIsActiveAndScopeOrderByTriggeredAtUtcDesc(
        Boolean isActive,
        EmergencyStopScope scope
    );

    List<EmergencyStopEventEntity> findByPortfolio_Id(Long portfolioId);
}
