package com.algoforge.repository;

import com.algoforge.entity.BacktestMetricsEntity;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BacktestMetricsRepository extends JpaRepository<BacktestMetricsEntity, Long> {

    Optional<BacktestMetricsEntity> findByBacktestRun_Id(Long backtestRunId);
}
