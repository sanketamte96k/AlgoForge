package com.algoforge.repository;

import com.algoforge.entity.PaperDailyPnlEntity;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaperDailyPnlRepository extends JpaRepository<PaperDailyPnlEntity, Long> {

    Optional<PaperDailyPnlEntity> findByPortfolio_IdAndPnlDateAndSettlementCurrency(
        Long portfolioId,
        LocalDate pnlDate,
        String settlementCurrency
    );

    /**
     * @deprecated Unbounded multi-year paper daily P&amp;L history; use
     *     {@link #findByPortfolio_IdOrderByPnlDateDescIdDesc(Long, Pageable)}
     *     or {@link #findByPortfolio_IdAndPnlDateLessThanEqualOrderByPnlDateDescIdDesc(Long, LocalDate, Pageable)} instead.
     */
    @Deprecated(since = "16.4.1.2")
    List<PaperDailyPnlEntity> findByPortfolio_IdOrderByPnlDateDesc(Long portfolioId);

    Page<PaperDailyPnlEntity> findByPortfolio_IdOrderByPnlDateDescIdDesc(Long portfolioId, Pageable pageable);

    Slice<PaperDailyPnlEntity> findByPortfolio_IdAndPnlDateLessThanEqualOrderByPnlDateDescIdDesc(
        Long portfolioId,
        LocalDate toDateInclusive,
        Pageable pageable
    );
}
