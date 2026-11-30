package com.algoforge.repository;

import com.algoforge.entity.MarginSnapshotEntity;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MarginSnapshotRepository extends JpaRepository<MarginSnapshotEntity, Long> {

    List<MarginSnapshotEntity> findByPortfolio_IdOrderByCapturedAtUtcDesc(Long portfolioId);
}
