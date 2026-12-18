package com.algoforge.repository;

import com.algoforge.entity.EmergencyStopEventEntity;
import com.algoforge.enums.EmergencyStopScope;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface EmergencyStopEventRepository extends JpaRepository<EmergencyStopEventEntity, Long> {

    Optional<EmergencyStopEventEntity> findByExternalUuid(UUID externalUuid);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT ese FROM EmergencyStopEventEntity ese WHERE ese.externalUuid = :externalUuid")
    Optional<EmergencyStopEventEntity> findByExternalUuidForUpdate(@Param("externalUuid") UUID externalUuid);

    List<EmergencyStopEventEntity> findByIsActiveAndScopeOrderByTriggeredAtUtcDesc(
        Boolean isActive,
        EmergencyStopScope scope
    );

    Slice<EmergencyStopEventEntity> findByIsActiveAndScopeOrderByTriggeredAtUtcDescIdDesc(
        Boolean isActive,
        EmergencyStopScope scope,
        Pageable pageable
    );

    Slice<EmergencyStopEventEntity> findByIsActiveTrueAndScopeInOrderByTriggeredAtUtcDescIdDesc(
        Collection<EmergencyStopScope> scopes,
        Pageable pageable
    );

    List<EmergencyStopEventEntity> findByPortfolio_Id(Long portfolioId);

    Page<EmergencyStopEventEntity> findByPortfolio_IdOrderByTriggeredAtUtcDescIdDesc(Long portfolioId, Pageable pageable);

    Slice<EmergencyStopEventEntity> findByPortfolio_IdAndIsActiveTrueOrderByTriggeredAtUtcDescIdDesc(
        Long portfolioId,
        Pageable pageable
    );

    boolean existsByPortfolio_IdAndIsActiveTrue(Long portfolioId);

    boolean existsByIsActiveTrueAndScopeIn(Collection<EmergencyStopScope> scopes);

    Page<EmergencyStopEventEntity> findAllByOrderByTriggeredAtUtcDescIdDesc(Pageable pageable);
}
