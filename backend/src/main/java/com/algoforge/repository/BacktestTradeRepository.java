package com.algoforge.repository;

import com.algoforge.entity.BacktestTradeEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BacktestTradeRepository extends JpaRepository<BacktestTradeEntity, Long> {

    /**
     * @deprecated Unbounded backtest trade scan; use
     *     {@link #findByBacktestRun_IdOrderByEntryTimeUtcAscIdAsc(Long, Pageable)}
     *     or {@link #findByBacktestRun_IdAndTradeSeqGreaterThanOrderByTradeSeqAscIdAsc(Long, Integer, Pageable)} instead.
     */
    @Deprecated(since = "16.4.1.2")
    List<BacktestTradeEntity> findByBacktestRun_IdOrderByEntryTimeUtcAsc(Long backtestRunId);

    Page<BacktestTradeEntity> findByBacktestRun_IdOrderByEntryTimeUtcAscIdAsc(Long backtestRunId, Pageable pageable);

    Slice<BacktestTradeEntity> findByBacktestRun_IdAndTradeSeqGreaterThanOrderByTradeSeqAscIdAsc(
        Long backtestRunId,
        Integer afterTradeSeq,
        Pageable pageable
    );

    Optional<BacktestTradeEntity> findByBacktestRun_IdAndTradeSeq(Long backtestRunId, Integer tradeSeq);
}
