package com.algoforge.repository;

import com.algoforge.entity.ValidationApprovalEntity;
import com.algoforge.enums.ApprovalDecision;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ValidationApprovalRepository extends JpaRepository<ValidationApprovalEntity, Long> {

    Optional<ValidationApprovalEntity> findByExternalUuid(UUID externalUuid);

    List<ValidationApprovalEntity> findByStrategyVersion_IdAndApprovalDecisionOrderByDecidedAtUtcDesc(
        Long strategyVersionId,
        ApprovalDecision approvalDecision
    );

    Page<ValidationApprovalEntity> findByStrategyVersion_IdAndApprovalDecisionOrderByDecidedAtUtcDescIdDesc(
        Long strategyVersionId,
        ApprovalDecision approvalDecision,
        Pageable pageable
    );

    List<ValidationApprovalEntity> findByValidationRun_Id(Long validationRunId);

    Slice<ValidationApprovalEntity> findByValidationRun_IdOrderByIdDesc(Long validationRunId, Pageable pageable);

    List<ValidationApprovalEntity> findByApprovedByUser_Id(Long approvedByUserId);

    Page<ValidationApprovalEntity> findByApprovedByUser_IdOrderByDecidedAtUtcDescIdDesc(
        Long approvedByUserId,
        Pageable pageable
    );
}
