package com.algoforge.repository;

import com.algoforge.entity.StrategyVersionEntity;
import com.algoforge.enums.StrategyLifecycleState;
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

public interface StrategyVersionRepository extends JpaRepository<StrategyVersionEntity, Long> {

    Optional<StrategyVersionEntity> findByExternalUuid(UUID externalUuid);

    Optional<StrategyVersionEntity> findByStrategy_IdAndExternalUuid(Long strategyId, UUID externalUuid);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT sv FROM StrategyVersionEntity sv WHERE sv.id = :id")
    Optional<StrategyVersionEntity> findByIdForUpdate(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT sv FROM StrategyVersionEntity sv WHERE sv.externalUuid = :externalUuid")
    Optional<StrategyVersionEntity> findByExternalUuidForUpdate(@Param("externalUuid") UUID externalUuid);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT sv FROM StrategyVersionEntity sv WHERE sv.strategy.id = :strategyId ORDER BY sv.versionNumber DESC, sv.id DESC")
    List<StrategyVersionEntity> findAllByStrategyIdForUpdateOrderByVersionNumberDesc(@Param("strategyId") Long strategyId);

    Optional<StrategyVersionEntity> findByStrategy_IdAndVersionSemver(Long strategyId, String versionSemver);

    Optional<StrategyVersionEntity> findByStrategy_IdAndVersionNumber(Long strategyId, Integer versionNumber);

    Optional<StrategyVersionEntity> findByStrategy_IdAndSpecSha256(Long strategyId, String specSha256);

    Page<StrategyVersionEntity> findByStrategy_IdOrderByVersionNumberDescIdDesc(Long strategyId, Pageable pageable);

    List<StrategyVersionEntity> findByLifecycleStateAndStrategy_Id(
        StrategyLifecycleState lifecycleState,
        Long strategyId
    );

    Page<StrategyVersionEntity> findByLifecycleStateAndStrategy_IdOrderByVersionNumberDescIdDesc(
        StrategyLifecycleState lifecycleState,
        Long strategyId,
        Pageable pageable
    );

    List<StrategyVersionEntity> findBySpecSha256(String specSha256);

    Slice<StrategyVersionEntity> findBySpecSha256OrderByIdDesc(String specSha256, Pageable pageable);
}
