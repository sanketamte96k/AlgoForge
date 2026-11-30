package com.algoforge.repository;

import com.algoforge.entity.ValidationApprovalEntity;
import com.algoforge.enums.ApprovalDecision;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ValidationApprovalRepository extends JpaRepository<ValidationApprovalEntity, Long> {

    Optional<ValidationApprovalEntity> findByExternalUuid(UUID externalUuid);

    List<ValidationApprovalEntity> findByStrategyVersion_IdAndApprovalDecisionOrderByDecidedAtUtcDesc(
        Long strategyVersionId,
        ApprovalDecision approvalDecision
    );

    List<ValidationApprovalEntity> findByValidationRun_Id(Long validationRunId);

    List<ValidationApprovalEntity> findByApprovedByUser_Id(Long approvedByUserId);
}
