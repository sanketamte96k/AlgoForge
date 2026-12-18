package com.algoforge.repository;

import com.algoforge.entity.PaperDailyPnlEntity;
import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PaperDailyPnlRepository extends JpaRepository<PaperDailyPnlEntity, Long> {

    /**
     * @deprecated Unbounded history; use {@link #findByPortfolio_IdOrderByPnlDateDescIdDesc(Long, Pageable)} instead.
     */
    @Deprecated(since = "16.4.1.2")
    List<PaperDailyPnlEntity> findByPortfolio_IdOrderByPnlDateDesc(Long portfolioId);

    Slice<PaperDailyPnlEntity> findByPortfolio_IdOrderByPnlDateDescIdDesc(Long portfolioId, Pageable pageable);

    Optional<PaperDailyPnlEntity> findByPortfolio_IdAndPnlDateAndSettlementCurrency(
        Long portfolioId,
        LocalDate pnlDate,
        String settlementCurrency
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT pdp FROM PaperDailyPnlEntity pdp WHERE pdp.portfolio.id = :portfolioId AND pdp.pnlDate = :pnlDate AND pdp.settlementCurrency = :currency")
    Optional<PaperDailyPnlEntity> findForUpdate(
        @Param("portfolioId") Long portfolioId,
        @Param("pnlDate") LocalDate pnlDate,
        @Param("currency") String currency
    );

    Page<PaperDailyPnlEntity> findByPortfolio_IdAndSettlementCurrencyOrderByPnlDateDesc(
        Long portfolioId,
        String settlementCurrency,
        Pageable pageable
    );
}
