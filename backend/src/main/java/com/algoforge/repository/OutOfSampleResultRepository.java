package com.algoforge.repository;

import com.algoforge.entity.OutOfSampleResultEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OutOfSampleResultRepository extends JpaRepository<OutOfSampleResultEntity, Long> {

    List<OutOfSampleResultEntity> findByWalkForwardRun_IdAndPassedFold(
        Long walkForwardRunId,
        Boolean passedFold
    );

    List<OutOfSampleResultEntity> findByWalkForwardRun_IdOrderByFoldIndexAsc(Long walkForwardRunId);

    Slice<OutOfSampleResultEntity> findByWalkForwardRun_IdAndPassedFoldOrderByFoldIndexAscIdAsc(
        Long walkForwardRunId,
        Boolean passedFold,
        Pageable pageable
    );

    Optional<OutOfSampleResultEntity> findByWalkForwardRun_IdAndFoldIndex(
        Long walkForwardRunId,
        Short foldIndex
    );

    List<OutOfSampleResultEntity> findByBacktestRun_Id(Long backtestRunId);

    Slice<OutOfSampleResultEntity> findByBacktestRun_IdOrderByIdAsc(Long backtestRunId, Pageable pageable);
}
