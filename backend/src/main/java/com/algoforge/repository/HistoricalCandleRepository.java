package com.algoforge.repository;

import com.algoforge.entity.HistoricalCandleEntity;
import com.algoforge.enums.CandleQualityFlag;
import com.algoforge.enums.StrategyTimeframe;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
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

    @Query(
        value = """
            SELECT c
              FROM HistoricalCandleEntity c
              JOIN FETCH c.marketDataSource s
             WHERE c.exchange.id = :exchangeId
               AND c.instrument.id = :instrumentId
               AND c.timeframe = :timeframe
               AND (:fromUtc IS NULL OR c.openTimeUtc >= :fromUtc)
               AND (:toUtc IS NULL OR c.openTimeUtc < :toUtc)
               AND (:closedOnly = FALSE OR c.isClosed = TRUE)
             ORDER BY c.openTimeUtc ASC, c.id ASC
            """,
        countQuery = """
            SELECT COUNT(c)
              FROM HistoricalCandleEntity c
             WHERE c.exchange.id = :exchangeId
               AND c.instrument.id = :instrumentId
               AND c.timeframe = :timeframe
               AND (:fromUtc IS NULL OR c.openTimeUtc >= :fromUtc)
               AND (:toUtc IS NULL OR c.openTimeUtc < :toUtc)
               AND (:closedOnly = FALSE OR c.isClosed = TRUE)
            """
    )
    Page<HistoricalCandleEntity> findStoredCandlesInRange(
        @Param("exchangeId") Long exchangeId,
        @Param("instrumentId") Long instrumentId,
        @Param("timeframe") StrategyTimeframe timeframe,
        @Param("fromUtc") Instant fromUtc,
        @Param("toUtc") Instant toUtc,
        @Param("closedOnly") boolean closedOnly,
        Pageable pageable
    );

    @Query("""
        SELECT c.openTimeUtc
          FROM HistoricalCandleEntity c
         WHERE c.exchange.id = :exchangeId
           AND c.instrument.id = :instrumentId
           AND c.timeframe = :timeframe
           AND c.openTimeUtc >= :fromUtc
           AND c.openTimeUtc < :toUtc
         ORDER BY c.openTimeUtc ASC
        """)
    Slice<Instant> findOpenTimesInRange(
        @Param("exchangeId") Long exchangeId,
        @Param("instrumentId") Long instrumentId,
        @Param("timeframe") StrategyTimeframe timeframe,
        @Param("fromUtc") Instant fromUtc,
        @Param("toUtc") Instant toUtc,
        Pageable pageable
    );

    @Query("""
        SELECT MIN(c.openTimeUtc), MAX(c.closeTimeUtc), COUNT(c)
          FROM HistoricalCandleEntity c
         WHERE c.exchange.id = :exchangeId
           AND c.instrument.id = :instrumentId
           AND c.timeframe = :timeframe
           AND c.isClosed = TRUE
        """)
    List<Object[]> summarizeCoverage(
        @Param("exchangeId") Long exchangeId,
        @Param("instrumentId") Long instrumentId,
        @Param("timeframe") StrategyTimeframe timeframe
    );

    @Query("""
        SELECT MIN(c.openTimeUtc), MAX(c.closeTimeUtc), COUNT(c)
          FROM HistoricalCandleEntity c
         WHERE c.exchange.id = :exchangeId
           AND c.instrument.id = :instrumentId
           AND c.timeframe = :timeframe
           AND c.isClosed = TRUE
           AND c.openTimeUtc >= :fromUtc
           AND c.openTimeUtc < :toUtc
        """)
    List<Object[]> summarizeCoverageInRange(
        @Param("exchangeId") Long exchangeId,
        @Param("instrumentId") Long instrumentId,
        @Param("timeframe") StrategyTimeframe timeframe,
        @Param("fromUtc") Instant fromUtc,
        @Param("toUtc") Instant toUtc
    );

    long countByExchange_IdAndInstrument_IdAndTimeframeAndQualityFlag(
        Long exchangeId,
        Long instrumentId,
        StrategyTimeframe timeframe,
        CandleQualityFlag qualityFlag
    );

    @Query("""
        SELECT COUNT(c)
          FROM HistoricalCandleEntity c
         WHERE c.exchange.id = :exchangeId
           AND c.instrument.id = :instrumentId
           AND c.timeframe = :timeframe
           AND c.isClosed = TRUE
           AND c.qualityFlag = :qualityFlag
           AND c.openTimeUtc >= :fromUtc
           AND c.openTimeUtc < :toUtc
        """)
    long countByQualityInRange(
        @Param("exchangeId") Long exchangeId,
        @Param("instrumentId") Long instrumentId,
        @Param("timeframe") StrategyTimeframe timeframe,
        @Param("qualityFlag") CandleQualityFlag qualityFlag,
        @Param("fromUtc") Instant fromUtc,
        @Param("toUtc") Instant toUtc
    );
}
