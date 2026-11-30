package com.algoforge.repository;

import com.algoforge.entity.ValidationRunEntity;
import com.algoforge.enums.ValidationOutcome;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ValidationRunRepository extends JpaRepository<ValidationRunEntity, Long> {

    Optional<ValidationRunEntity> findByExternalUuid(UUID externalUuid);

    List<ValidationRunEntity> findByStrategyVersion_IdAndOverallOutcomeOrderByCreatedAtUtcDesc(
        Long strategyVersionId,
        ValidationOutcome overallOutcome
    );

    Page<ValidationRunEntity> findByStrategyVersion_IdAndOverallOutcomeOrderByCreatedAtUtcDescIdDesc(
        Long strategyVersionId,
        ValidationOutcome overallOutcome,
        Pageable pageable
    );

    List<ValidationRunEntity> findByBacktestRun_Id(Long backtestRunId);

    Slice<ValidationRunEntity> findByBacktestRun_IdOrderByIdDesc(Long backtestRunId, Pageable pageable);

    List<ValidationRunEntity> findByInitiatedBy_Id(Long initiatedByUserId);

    Page<ValidationRunEntity> findByInitiatedBy_IdOrderByCreatedAtUtcDescIdDesc(
        Long initiatedByUserId,
        Pageable pageable
    );
}
