package com.algoforge.repository;

import com.algoforge.entity.ValidationEvidenceEntity;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ValidationEvidenceRepository extends JpaRepository<ValidationEvidenceEntity, Long> {

    List<ValidationEvidenceEntity> findByValidationRun_Id(Long validationRunId);

    List<ValidationEvidenceEntity> findByValidationCheck_Id(Long validationCheckId);
}
