package com.algoforge.repository;

import com.algoforge.entity.ValidationResultEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ValidationResultRepository extends JpaRepository<ValidationResultEntity, Long> {

    Optional<ValidationResultEntity> findByValidationRun_Id(Long validationRunId);

    List<ValidationResultEntity> findByStrategyVersion_IdAndEligibleForManualLiveReview(
        Long strategyVersionId,
        Boolean eligibleForManualLiveReview
    );
}
