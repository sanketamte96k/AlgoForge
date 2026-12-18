package com.algoforge.repository;

import com.algoforge.entity.PaperMarketDataHealthEntity;
import com.algoforge.enums.PaperFeedHealthStatus;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PaperMarketDataHealthRepository extends JpaRepository<PaperMarketDataHealthEntity, Long> {

    Optional<PaperMarketDataHealthEntity> findByInstrument_Id(Long instrumentId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT h FROM PaperMarketDataHealthEntity h WHERE h.instrument.id = :instrumentId")
    Optional<PaperMarketDataHealthEntity> findByInstrumentIdForUpdate(@Param("instrumentId") Long instrumentId);

    Optional<PaperMarketDataHealthEntity> findByInstrumentSymbol(String instrumentSymbol);

    Page<PaperMarketDataHealthEntity> findAllByOrderByInstrumentSymbolAsc(Pageable pageable);

    long countByHealthStatusIn(Collection<PaperFeedHealthStatus> statuses);
}
