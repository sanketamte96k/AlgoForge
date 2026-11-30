package com.algoforge.repository;

import com.algoforge.entity.PaperDailyPnlEntity;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaperDailyPnlRepository extends JpaRepository<PaperDailyPnlEntity, Long> {

    Optional<PaperDailyPnlEntity> findByPortfolio_IdAndPnlDateAndSettlementCurrency(
        Long portfolioId,
        LocalDate pnlDate,
        String settlementCurrency
    );

    List<PaperDailyPnlEntity> findByPortfolio_IdOrderByPnlDateDesc(Long portfolioId);
}
