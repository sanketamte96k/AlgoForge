package com.algoforge.repository;

import com.algoforge.entity.BacktestRiskEventEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BacktestRiskEventRepository extends JpaRepository<BacktestRiskEventEntity, Long> {

    Page<BacktestRiskEventEntity> findByBacktestRun_IdOrderByEventTimeUtcAscIdAsc(
        Long backtestRunId,
        Pageable pageable
    );
}
