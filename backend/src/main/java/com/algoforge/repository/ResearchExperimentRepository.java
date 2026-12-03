package com.algoforge.repository;

import com.algoforge.entity.ResearchExperimentEntity;
import com.algoforge.enums.AsyncJobStatus;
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

public interface ResearchExperimentRepository extends JpaRepository<ResearchExperimentEntity, Long> {

    Optional<ResearchExperimentEntity> findByExternalUuid(UUID externalUuid);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT re FROM ResearchExperimentEntity re WHERE re.id = :id")
    Optional<ResearchExperimentEntity> findByIdForUpdate(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT re FROM ResearchExperimentEntity re WHERE re.externalUuid = :externalUuid")
    Optional<ResearchExperimentEntity> findByExternalUuidForUpdate(@Param("externalUuid") UUID externalUuid);

    List<ResearchExperimentEntity> findByUser_IdOrderByCreatedAtUtcDesc(Long userId);

    Page<ResearchExperimentEntity> findByUser_IdOrderByCreatedAtUtcDescIdDesc(Long userId, Pageable pageable);

    Page<ResearchExperimentEntity> findByUser_IdAndStatusOrderByCreatedAtUtcDescIdDesc(
        Long userId,
        AsyncJobStatus status,
        Pageable pageable
    );

    Page<ResearchExperimentEntity> findAllByOrderByCreatedAtUtcDescIdDesc(Pageable pageable);

    Page<ResearchExperimentEntity> findByStatusOrderByCreatedAtUtcDescIdDesc(AsyncJobStatus status, Pageable pageable);

    List<ResearchExperimentEntity> findByStrategyVersion_Id(Long strategyVersionId);

    Slice<ResearchExperimentEntity> findByStrategyVersion_IdOrderByIdDesc(Long strategyVersionId, Pageable pageable);

    Page<ResearchExperimentEntity> findByStrategyVersion_IdOrderByCreatedAtUtcDescIdDesc(
        Long strategyVersionId,
        Pageable pageable
    );

    boolean existsByStrategyVersion_IdAndStatus(Long strategyVersionId, AsyncJobStatus status);

    @Query("SELECT re.status, COUNT(re) FROM ResearchExperimentEntity re WHERE re.user.id = :userId GROUP BY re.status")
    List<Object[]> countByStatusForUser(@Param("userId") Long userId);
}
