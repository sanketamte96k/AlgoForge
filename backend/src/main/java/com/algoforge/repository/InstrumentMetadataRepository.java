package com.algoforge.repository;

import com.algoforge.entity.InstrumentMetadataEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface InstrumentMetadataRepository extends JpaRepository<InstrumentMetadataEntity, Long> {

    Optional<InstrumentMetadataEntity> findByInstrument_Id(Long instrumentId);

    List<InstrumentMetadataEntity> findByCorrelationGroup(String correlationGroup);
}
