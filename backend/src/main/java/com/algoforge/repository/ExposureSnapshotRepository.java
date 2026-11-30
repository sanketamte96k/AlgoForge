package com.algoforge.repository;

import com.algoforge.entity.ExposureSnapshotEntity;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ExposureSnapshotRepository extends JpaRepository<ExposureSnapshotEntity, Long> {

    List<ExposureSnapshotEntity> findByPortfolio_IdAndInstrument_IdOrderByCapturedAtUtcDesc(
        Long portfolioId,
        Long instrumentId
    );

    List<ExposureSnapshotEntity> findByPortfolio_IdOrderByCapturedAtUtcDesc(Long portfolioId);
}
