package com.algoforge.repository;

import com.algoforge.entity.MonthlyPnlEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MonthlyPnlRepository extends JpaRepository<MonthlyPnlEntity, Long> {

    Optional<MonthlyPnlEntity> findByPortfolio_IdAndPnlYearAndPnlMonthAndSettlementCurrency(
        Long portfolioId,
        Short pnlYear,
        Byte pnlMonth,
        String settlementCurrency
    );

    List<MonthlyPnlEntity> findByPortfolio_IdOrderByPnlYearDescPnlMonthDesc(Long portfolioId);

    Page<MonthlyPnlEntity> findByPortfolio_IdOrderByPnlYearDescPnlMonthDescIdDesc(Long portfolioId, Pageable pageable);
}
