package com.algoforge.repository;

import com.algoforge.entity.ResearchExperimentEntity;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ResearchExperimentRepository extends JpaRepository<ResearchExperimentEntity, Long> {

    Optional<ResearchExperimentEntity> findByExternalUuid(UUID externalUuid);

    List<ResearchExperimentEntity> findByUser_IdOrderByCreatedAtUtcDesc(Long userId);

    Page<ResearchExperimentEntity> findByUser_IdOrderByCreatedAtUtcDescIdDesc(Long userId, Pageable pageable);

    List<ResearchExperimentEntity> findByStrategyVersion_Id(Long strategyVersionId);

    Slice<ResearchExperimentEntity> findByStrategyVersion_IdOrderByIdDesc(Long strategyVersionId, Pageable pageable);
}
