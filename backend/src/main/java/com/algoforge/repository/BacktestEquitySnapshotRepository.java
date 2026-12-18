package com.algoforge.repository;

import com.algoforge.entity.BacktestEquitySnapshotEntity;
import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BacktestEquitySnapshotRepository extends JpaRepository<BacktestEquitySnapshotEntity, Long> {

    /**
     * @deprecated Unbounded equity curve scan; use
     *     {@link #findByBacktestRun_IdOrderBySnapshotTimeUtcAscIdAsc(Long, Pageable)}
     *     or {@link #findByBacktestRun_IdAndSnapshotTimeUtcGreaterThanOrderBySnapshotTimeUtcAscIdAsc(Long, Instant, Pageable)} instead.
     */
    @Deprecated(since = "16.4.1.2")
    List<BacktestEquitySnapshotEntity> findByBacktestRun_IdOrderBySnapshotTimeUtcAsc(Long backtestRunId);

    Slice<BacktestEquitySnapshotEntity> findByBacktestRun_IdOrderBySnapshotTimeUtcAscIdAsc(
        Long backtestRunId,
        Pageable pageable
    );

    Page<BacktestEquitySnapshotEntity> findPageByBacktestRun_IdOrderBySnapshotTimeUtcAscIdAsc(
        Long backtestRunId,
        Pageable pageable
    );

    Slice<BacktestEquitySnapshotEntity> findByBacktestRun_IdAndSnapshotTimeUtcGreaterThanOrderBySnapshotTimeUtcAscIdAsc(
        Long backtestRunId,
        Instant afterSnapshotTimeUtc,
        Pageable pageable
    );
}
