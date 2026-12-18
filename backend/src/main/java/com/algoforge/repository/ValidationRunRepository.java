package com.algoforge.repository;

import com.algoforge.entity.ValidationRunEntity;
import com.algoforge.enums.QualificationStatus;
import com.algoforge.enums.ValidationOutcome;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ValidationRunRepository extends JpaRepository<ValidationRunEntity, Long> {

    Optional<ValidationRunEntity> findByExternalUuid(UUID externalUuid);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT vr FROM ValidationRunEntity vr WHERE vr.externalUuid = :externalUuid")
    Optional<ValidationRunEntity> findByExternalUuidForUpdate(@Param("externalUuid") UUID externalUuid);

    Optional<ValidationRunEntity> findByInitiatedBy_IdAndIdempotencyKey(Long initiatedByUserId, String idempotencyKey);

    Page<ValidationRunEntity> findAllByOrderByCreatedAtUtcDescIdDesc(Pageable pageable);

    Page<ValidationRunEntity> findByStrategyVersion_IdOrderByCreatedAtUtcDescIdDesc(Long strategyVersionId, Pageable pageable);

    Page<ValidationRunEntity> findByStrategyVersion_Strategy_ExternalUuidOrderByCreatedAtUtcDescIdDesc(UUID strategyUuid, Pageable pageable);

    Page<ValidationRunEntity> findByQualificationStatusOrderByCreatedAtUtcDescIdDesc(QualificationStatus status, Pageable pageable);

    Optional<ValidationRunEntity> findTop1ByStrategyVersion_Strategy_IdOrderByCreatedAtUtcDescIdDesc(Long strategyId);

    Optional<ValidationRunEntity> findTop1ByStrategyVersion_IdOrderByCreatedAtUtcDescIdDesc(Long strategyVersionId);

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
