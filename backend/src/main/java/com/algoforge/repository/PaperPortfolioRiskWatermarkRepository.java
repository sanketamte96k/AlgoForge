package com.algoforge.repository;

import com.algoforge.entity.PaperPortfolioRiskWatermarkEntity;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PaperPortfolioRiskWatermarkRepository extends JpaRepository<PaperPortfolioRiskWatermarkEntity, Long> {

    Optional<PaperPortfolioRiskWatermarkEntity> findByPortfolio_IdAndCurrency(Long portfolioId, String currency);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT w FROM PaperPortfolioRiskWatermarkEntity w WHERE w.portfolio.id = :portfolioId AND w.currency = :currency")
    Optional<PaperPortfolioRiskWatermarkEntity> findForUpdate(
        @Param("portfolioId") Long portfolioId,
        @Param("currency") String currency
    );
}
