package com.algoforge.repository;

import com.algoforge.entity.BacktestConfigurationEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BacktestConfigurationRepository extends JpaRepository<BacktestConfigurationEntity, Long> {

    Optional<BacktestConfigurationEntity> findByBacktestRun_Id(Long backtestRunId);

    List<BacktestConfigurationEntity> findByExchangeContractSpec_Id(Long exchangeContractSpecId);
}
