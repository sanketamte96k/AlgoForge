package com.algoforge.repository;

import com.algoforge.entity.DailyPnlEntity;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DailyPnlRepository extends JpaRepository<DailyPnlEntity, Long> {

    Optional<DailyPnlEntity> findByPortfolio_IdAndPnlDateAndSettlementCurrency(
        Long portfolioId,
        LocalDate pnlDate,
        String settlementCurrency
    );

    /**
     * @deprecated Unbounded multi-year daily P&amp;L history; use
     *     {@link #findByPortfolio_IdOrderByPnlDateDescIdDesc(Long, Pageable)}
     *     or {@link #findByPortfolio_IdAndPnlDateLessThanEqualOrderByPnlDateDescIdDesc(Long, LocalDate, Pageable)} instead.
     */
    @Deprecated(since = "16.4.1.2")
    List<DailyPnlEntity> findByPortfolio_IdOrderByPnlDateDesc(Long portfolioId);

    Page<DailyPnlEntity> findByPortfolio_IdOrderByPnlDateDescIdDesc(Long portfolioId, Pageable pageable);

    Slice<DailyPnlEntity> findByPortfolio_IdAndPnlDateLessThanEqualOrderByPnlDateDescIdDesc(
        Long portfolioId,
        LocalDate toDateInclusive,
        Pageable pageable
    );
}
