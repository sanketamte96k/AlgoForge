package com.algoforge.repository;

import com.algoforge.entity.InstrumentRiskLimitEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface InstrumentRiskLimitRepository extends JpaRepository<InstrumentRiskLimitEntity, Long> {

    Optional<InstrumentRiskLimitEntity> findByRiskConfiguration_IdAndInstrument_Id(
        Long riskConfigurationId,
        Long instrumentId
    );

    List<InstrumentRiskLimitEntity> findByInstrument_Id(Long instrumentId);
}
