package com.algoforge.repository;

import com.algoforge.entity.HistoricalCandleEntity;
import com.algoforge.enums.StrategyTimeframe;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface HistoricalCandleRepository extends JpaRepository<HistoricalCandleEntity, Long> {

    Optional<HistoricalCandleEntity> findByExchange_IdAndInstrument_IdAndTimeframeAndOpenTimeUtc(
        Long exchangeId,
        Long instrumentId,
        StrategyTimeframe timeframe,
        Instant openTimeUtc
    );

    /**
     * @deprecated Unbounded time-series scan; use
     *     {@link #findByInstrument_IdAndTimeframeOrderByOpenTimeUtcDescIdDesc(Long, StrategyTimeframe, Pageable)}
     *     or {@link #findSliceBeforeCursor(Long, StrategyTimeframe, Instant, Long, Pageable)} instead.
     */
    @Deprecated(since = "16.4.1.2")
    List<HistoricalCandleEntity> findByInstrument_IdAndTimeframeOrderByOpenTimeUtcDesc(
        Long instrumentId,
        StrategyTimeframe timeframe
    );

    Slice<HistoricalCandleEntity> findByInstrument_IdAndTimeframeOrderByOpenTimeUtcDescIdDesc(
        Long instrumentId,
        StrategyTimeframe timeframe,
        Pageable pageable
    );

    @Query("""
        SELECT c
          FROM HistoricalCandleEntity c
         WHERE c.instrument.id = :instrumentId
           AND c.timeframe = :timeframe
           AND (
               c.openTimeUtc < :cursorOpenTimeUtc
               OR (c.openTimeUtc = :cursorOpenTimeUtc AND c.id < :cursorId)
           )
         ORDER BY c.openTimeUtc DESC, c.id DESC
        """)
    Slice<HistoricalCandleEntity> findSliceBeforeCursor(
        @Param("instrumentId") Long instrumentId,
        @Param("timeframe") StrategyTimeframe timeframe,
        @Param("cursorOpenTimeUtc") Instant cursorOpenTimeUtc,
        @Param("cursorId") Long cursorId,
        Pageable pageable
    );

    @Query("""
        SELECT c
          FROM HistoricalCandleEntity c
         WHERE c.exchange.id = :exchangeId
           AND c.instrument.id = :instrumentId
           AND c.timeframe = :timeframe
           AND c.openTimeUtc > :afterOpenTimeUtc
         ORDER BY c.openTimeUtc ASC, c.id ASC
        """)
    Slice<HistoricalCandleEntity> findForwardSliceAfterOpenTime(
        @Param("exchangeId") Long exchangeId,
        @Param("instrumentId") Long instrumentId,
        @Param("timeframe") StrategyTimeframe timeframe,
        @Param("afterOpenTimeUtc") Instant afterOpenTimeUtc,
        Pageable pageable
    );

    /**
     * @deprecated Unbounded job-candle scan; use
     *     {@link #findByHistoricalDataJob_IdOrderByIdAsc(Long, Pageable)} instead.
     */
    @Deprecated(since = "16.4.1.2")
    List<HistoricalCandleEntity> findByHistoricalDataJob_Id(Long historicalDataJobId);

    Slice<HistoricalCandleEntity> findByHistoricalDataJob_IdOrderByIdAsc(Long historicalDataJobId, Pageable pageable);
}
