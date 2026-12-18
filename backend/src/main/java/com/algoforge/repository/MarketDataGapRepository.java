package com.algoforge.repository;

import com.algoforge.entity.MarketDataGapEntity;
import com.algoforge.enums.MarketDataGapStatus;
import com.algoforge.enums.StrategyTimeframe;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MarketDataGapRepository extends JpaRepository<MarketDataGapEntity, Long> {

    Optional<MarketDataGapEntity> findByExternalUuid(UUID externalUuid);

    Optional<MarketDataGapEntity> findByExchange_IdAndInstrument_IdAndTimeframeAndGapStartUtc(
        Long exchangeId,
        Long instrumentId,
        StrategyTimeframe timeframe,
        Instant gapStartUtc
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        SELECT g
          FROM MarketDataGapEntity g
         WHERE g.exchange.id = :exchangeId
           AND g.instrument.id = :instrumentId
           AND g.timeframe = :timeframe
           AND g.gapStartUtc <= :endUtc
           AND g.gapEndUtc >= :startUtc
         ORDER BY g.gapStartUtc ASC, g.id ASC
        """)
    List<MarketDataGapEntity> findOverlappingOrAdjacentForUpdate(
        @Param("exchangeId") Long exchangeId,
        @Param("instrumentId") Long instrumentId,
        @Param("timeframe") StrategyTimeframe timeframe,
        @Param("startUtc") Instant startUtc,
        @Param("endUtc") Instant endUtc
    );

    @Query("""
        SELECT g
          FROM MarketDataGapEntity g
         WHERE g.exchange.id = :exchangeId
           AND g.instrument.id = :instrumentId
           AND g.timeframe = :timeframe
           AND g.gapStartUtc < :endUtc
           AND g.gapEndUtc > :startUtc
         ORDER BY g.gapStartUtc ASC, g.id ASC
        """)
    List<MarketDataGapEntity> findOverlappingGapsInRange(
        @Param("exchangeId") Long exchangeId,
        @Param("instrumentId") Long instrumentId,
        @Param("timeframe") StrategyTimeframe timeframe,
        @Param("startUtc") Instant startUtc,
        @Param("endUtc") Instant endUtc
    );

    @Query(
        value = """
            SELECT g
              FROM MarketDataGapEntity g
              JOIN FETCH g.exchange e
              JOIN FETCH g.instrument i
             WHERE (:instrumentId IS NULL OR i.id = :instrumentId)
               AND (:timeframe IS NULL OR g.timeframe = :timeframe)
               AND (:status IS NULL OR g.gapStatus = :status)
               AND (:fromUtc IS NULL OR g.gapEndUtc > :fromUtc)
               AND (:toUtc IS NULL OR g.gapStartUtc < :toUtc)
             ORDER BY g.gapStartUtc ASC, g.id ASC
            """,
        countQuery = """
            SELECT COUNT(g)
              FROM MarketDataGapEntity g
             WHERE (:instrumentId IS NULL OR g.instrument.id = :instrumentId)
               AND (:timeframe IS NULL OR g.timeframe = :timeframe)
               AND (:status IS NULL OR g.gapStatus = :status)
               AND (:fromUtc IS NULL OR g.gapEndUtc > :fromUtc)
               AND (:toUtc IS NULL OR g.gapStartUtc < :toUtc)
            """
    )
    Page<MarketDataGapEntity> findFilteredGaps(
        @Param("instrumentId") Long instrumentId,
        @Param("timeframe") StrategyTimeframe timeframe,
        @Param("status") MarketDataGapStatus status,
        @Param("fromUtc") Instant fromUtc,
        @Param("toUtc") Instant toUtc,
        Pageable pageable
    );

    long countByExchange_IdAndInstrument_IdAndTimeframeAndGapStatusIn(
        Long exchangeId,
        Long instrumentId,
        StrategyTimeframe timeframe,
        Collection<MarketDataGapStatus> statuses
    );
}
