package com.algoforge.repository;

import com.algoforge.entity.ValidationFailureEntity;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ValidationFailureRepository extends JpaRepository<ValidationFailureEntity, Long> {

    List<ValidationFailureEntity> findByValidationRun_Id(Long validationRunId);

    List<ValidationFailureEntity> findByValidationRun_IdOrderByIdAsc(Long validationRunId);

    List<ValidationFailureEntity> findByValidationCheck_Id(Long validationCheckId);
}
