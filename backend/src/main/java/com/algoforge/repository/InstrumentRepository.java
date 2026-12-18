package com.algoforge.repository;

import com.algoforge.entity.InstrumentEntity;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface InstrumentRepository extends JpaRepository<InstrumentEntity, Long> {

    Optional<InstrumentEntity> findByExternalUuid(UUID externalUuid);

    Optional<InstrumentEntity> findBySymbol(String symbol);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT i FROM InstrumentEntity i WHERE i.id = :id")
    Optional<InstrumentEntity> findByIdForUpdate(@Param("id") Long id);

    List<InstrumentEntity> findByIsSupportedTrueOrderBySymbolAsc();
}
