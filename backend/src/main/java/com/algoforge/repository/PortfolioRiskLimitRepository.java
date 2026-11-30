package com.algoforge.repository;

import com.algoforge.entity.PortfolioRiskLimitEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PortfolioRiskLimitRepository extends JpaRepository<PortfolioRiskLimitEntity, Long> {

    Optional<PortfolioRiskLimitEntity> findByRiskConfiguration_IdAndPortfolio_Id(
        Long riskConfigurationId,
        Long portfolioId
    );

    List<PortfolioRiskLimitEntity> findByPortfolio_Id(Long portfolioId);
}
