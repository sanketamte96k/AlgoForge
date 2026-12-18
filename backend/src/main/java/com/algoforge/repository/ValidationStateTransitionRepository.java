package com.algoforge.repository;

import com.algoforge.entity.ValidationStateTransitionEntity;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ValidationStateTransitionRepository extends JpaRepository<ValidationStateTransitionEntity, Long> {

    List<ValidationStateTransitionEntity> findByValidationRun_IdOrderByTransitionedAtUtcAscIdAsc(Long validationRunId);

    Page<ValidationStateTransitionEntity> findByValidationRun_IdOrderByTransitionedAtUtcDescIdDesc(
        Long validationRunId,
        Pageable pageable
    );
}
