package com.algoforge.repository;

import com.algoforge.entity.AssetAllocationEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AssetAllocationRepository extends JpaRepository<AssetAllocationEntity, Long> {

    Optional<AssetAllocationEntity> findByPortfolio_IdAndInstrument_Id(Long portfolioId, Long instrumentId);

    List<AssetAllocationEntity> findByPortfolio_Id(Long portfolioId);

    List<AssetAllocationEntity> findByInstrument_Id(Long instrumentId);
}
