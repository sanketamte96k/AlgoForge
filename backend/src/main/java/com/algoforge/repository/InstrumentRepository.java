package com.algoforge.repository;

import com.algoforge.entity.InstrumentEntity;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface InstrumentRepository extends JpaRepository<InstrumentEntity, Long> {

    Optional<InstrumentEntity> findByExternalUuid(UUID externalUuid);

    Optional<InstrumentEntity> findBySymbol(String symbol);

    List<InstrumentEntity> findByIsSupportedTrueOrderBySymbolAsc();
}
