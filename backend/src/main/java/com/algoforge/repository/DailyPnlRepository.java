package com.algoforge.repository;

import com.algoforge.entity.DailyPnlEntity;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DailyPnlRepository extends JpaRepository<DailyPnlEntity, Long> {

    Optional<DailyPnlEntity> findByPortfolio_IdAndPnlDateAndSettlementCurrency(
        Long portfolioId,
        LocalDate pnlDate,
        String settlementCurrency
    );

    List<DailyPnlEntity> findByPortfolio_IdOrderByPnlDateDesc(Long portfolioId);
}
