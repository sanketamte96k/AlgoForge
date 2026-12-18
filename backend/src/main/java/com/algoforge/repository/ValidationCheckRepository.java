package com.algoforge.repository;

import com.algoforge.entity.ValidationCheckEntity;
import com.algoforge.enums.ValidationOutcome;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ValidationCheckRepository extends JpaRepository<ValidationCheckEntity, Long> {

    List<ValidationCheckEntity> findByValidationRun_IdOrderByIdAsc(Long validationRunId);

    Optional<ValidationCheckEntity> findByValidationRun_IdAndCheckCode(Long validationRunId, String checkCode);

    List<ValidationCheckEntity> findByValidationRun_IdAndCheckOutcome(
        Long validationRunId,
        ValidationOutcome checkOutcome
    );
}
