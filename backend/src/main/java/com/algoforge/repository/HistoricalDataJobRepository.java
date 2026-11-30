package com.algoforge.repository;

import com.algoforge.entity.HistoricalDataJobEntity;
import com.algoforge.enums.AsyncJobStatus;
import com.algoforge.enums.StrategyTimeframe;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;

public interface HistoricalDataJobRepository extends JpaRepository<HistoricalDataJobEntity, Long> {

    Optional<HistoricalDataJobEntity> findByExternalUuid(UUID externalUuid);

    List<HistoricalDataJobEntity> findByInstrument_IdAndTimeframeOrderByRangeEndUtcDesc(
        Long instrumentId,
        StrategyTimeframe timeframe
    );

    Page<HistoricalDataJobEntity> findByInstrument_IdAndTimeframeOrderByRangeEndUtcDescIdDesc(
        Long instrumentId,
        StrategyTimeframe timeframe,
        Pageable pageable
    );

    List<HistoricalDataJobEntity> findByJobStatus(AsyncJobStatus jobStatus);

    Slice<HistoricalDataJobEntity> findByJobStatusOrderByIdDesc(AsyncJobStatus jobStatus, Pageable pageable);
}
