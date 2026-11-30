package com.algoforge.repository;

import com.algoforge.entity.PortfolioBalanceEntity;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PortfolioBalanceRepository extends JpaRepository<PortfolioBalanceEntity, Long> {

    Optional<PortfolioBalanceEntity> findByPortfolio_IdAndCurrency(Long portfolioId, String currency);

    List<PortfolioBalanceEntity> findByPortfolio_Id(Long portfolioId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT pb FROM PortfolioBalanceEntity pb WHERE pb.id = :id")
    Optional<PortfolioBalanceEntity> findByIdForUpdate(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT pb FROM PortfolioBalanceEntity pb WHERE pb.portfolio.id = :portfolioId AND pb.currency = :currency")
    Optional<PortfolioBalanceEntity> findByPortfolioIdAndCurrencyForUpdate(
        @Param("portfolioId") Long portfolioId,
        @Param("currency") String currency
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT pb FROM PortfolioBalanceEntity pb WHERE pb.portfolio.id = :portfolioId ORDER BY pb.currency ASC, pb.id ASC")
    List<PortfolioBalanceEntity> findByPortfolioIdForUpdateOrderByCurrencyAsc(@Param("portfolioId") Long portfolioId);
}
