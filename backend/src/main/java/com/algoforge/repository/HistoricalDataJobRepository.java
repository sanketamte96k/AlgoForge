package com.algoforge.repository;

import com.algoforge.entity.HistoricalDataJobEntity;
import com.algoforge.enums.HistoricalDataJobStatus;
import com.algoforge.enums.StrategyTimeframe;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface HistoricalDataJobRepository extends JpaRepository<HistoricalDataJobEntity, Long> {

    Optional<HistoricalDataJobEntity> findByExternalUuid(UUID externalUuid);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT j FROM HistoricalDataJobEntity j WHERE j.externalUuid = :externalUuid")
    Optional<HistoricalDataJobEntity> findByExternalUuidForUpdate(@Param("externalUuid") UUID externalUuid);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT j FROM HistoricalDataJobEntity j WHERE j.id = :id")
    Optional<HistoricalDataJobEntity> findByIdForUpdate(@Param("id") Long id);

    List<HistoricalDataJobEntity> findByInstrument_IdAndTimeframeOrderByRangeEndUtcDesc(
        Long instrumentId,
        StrategyTimeframe timeframe
    );

    Page<HistoricalDataJobEntity> findByInstrument_IdAndTimeframeOrderByRangeEndUtcDescIdDesc(
        Long instrumentId,
        StrategyTimeframe timeframe,
        Pageable pageable
    );

    List<HistoricalDataJobEntity> findByJobStatus(HistoricalDataJobStatus jobStatus);

    Slice<HistoricalDataJobEntity> findByJobStatusOrderByIdDesc(HistoricalDataJobStatus jobStatus, Pageable pageable);

    @Query("""
        SELECT j
          FROM HistoricalDataJobEntity j
         WHERE j.exchange.id = :exchangeId
           AND j.instrument.id = :instrumentId
           AND j.timeframe = :timeframe
           AND j.jobStatus IN :statuses
           AND j.rangeStartUtc < :rangeEndUtc
           AND j.rangeEndUtc > :rangeStartUtc
        """)
    List<HistoricalDataJobEntity> findOverlappingJobsForScope(
        @Param("exchangeId") Long exchangeId,
        @Param("instrumentId") Long instrumentId,
        @Param("timeframe") StrategyTimeframe timeframe,
        @Param("statuses") Collection<HistoricalDataJobStatus> statuses,
        @Param("rangeStartUtc") Instant rangeStartUtc,
        @Param("rangeEndUtc") Instant rangeEndUtc
    );

    @Query(
        value = """
            SELECT j
              FROM HistoricalDataJobEntity j
              JOIN FETCH j.exchange e
              JOIN FETCH j.instrument i
              LEFT JOIN FETCH j.triggeredBy u
             WHERE (:instrumentId IS NULL OR i.id = :instrumentId)
               AND (:timeframe IS NULL OR j.timeframe = :timeframe)
               AND (:jobStatus IS NULL OR j.jobStatus = :jobStatus)
             ORDER BY j.createdAtUtc DESC, j.id DESC
            """,
        countQuery = """
            SELECT COUNT(j)
              FROM HistoricalDataJobEntity j
             WHERE (:instrumentId IS NULL OR j.instrument.id = :instrumentId)
               AND (:timeframe IS NULL OR j.timeframe = :timeframe)
               AND (:jobStatus IS NULL OR j.jobStatus = :jobStatus)
            """
    )
    Page<HistoricalDataJobEntity> findFilteredJobs(
        @Param("instrumentId") Long instrumentId,
        @Param("timeframe") StrategyTimeframe timeframe,
        @Param("jobStatus") HistoricalDataJobStatus jobStatus,
        Pageable pageable
    );

    Optional<HistoricalDataJobEntity> findTopByExchange_IdAndInstrument_IdAndTimeframeAndAvailableRangeStartUtcIsNotNullOrderByUpdatedAtUtcDescIdDesc(
        Long exchangeId,
        Long instrumentId,
        StrategyTimeframe timeframe
    );
}
