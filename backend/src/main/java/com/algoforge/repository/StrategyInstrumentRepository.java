package com.algoforge.repository;

import com.algoforge.entity.StrategyInstrumentEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StrategyInstrumentRepository extends JpaRepository<StrategyInstrumentEntity, Long> {

    Optional<StrategyInstrumentEntity> findByStrategyVersion_IdAndInstrument_Id(
        Long strategyVersionId,
        Long instrumentId
    );

    List<StrategyInstrumentEntity> findByInstrument_IdAndStrategyVersion_Id(
        Long instrumentId,
        Long strategyVersionId
    );
}
