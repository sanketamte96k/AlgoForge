package com.algoforge.repository;

import com.algoforge.entity.StrategyVersionEntity;
import com.algoforge.enums.StrategyLifecycleState;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StrategyVersionRepository extends JpaRepository<StrategyVersionEntity, Long> {

    Optional<StrategyVersionEntity> findByExternalUuid(UUID externalUuid);

    Optional<StrategyVersionEntity> findByStrategy_IdAndVersionSemver(Long strategyId, String versionSemver);

    Optional<StrategyVersionEntity> findByStrategy_IdAndVersionNumber(Long strategyId, Integer versionNumber);

    Optional<StrategyVersionEntity> findByStrategy_IdAndSpecSha256(Long strategyId, String specSha256);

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
