package com.algoforge.repository;

import com.algoforge.entity.StrategyEntity;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StrategyRepository extends JpaRepository<StrategyEntity, Long> {

    Optional<StrategyEntity> findByExternalUuid(UUID externalUuid);

    Optional<StrategyEntity> findByOwnerUser_IdAndSlug(Long ownerUserId, String slug);

    List<StrategyEntity> findByOwnerUser_IdAndArchivedAtUtcIsNull(Long ownerUserId);
}
