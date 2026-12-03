package com.algoforge.repository;

import com.algoforge.entity.AssetAllocationEntity;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AssetAllocationRepository extends JpaRepository<AssetAllocationEntity, Long> {

    Optional<AssetAllocationEntity> findByPortfolio_IdAndInstrument_Id(Long portfolioId, Long instrumentId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT aa FROM AssetAllocationEntity aa WHERE aa.portfolio.id = :portfolioId ORDER BY aa.id ASC")
    List<AssetAllocationEntity> findByPortfolioIdForUpdateOrderByIdAsc(@Param("portfolioId") Long portfolioId);

    List<AssetAllocationEntity> findByPortfolio_Id(Long portfolioId);

    Page<AssetAllocationEntity> findByPortfolio_IdOrderByIdAsc(Long portfolioId, Pageable pageable);

    List<AssetAllocationEntity> findByInstrument_Id(Long instrumentId);
}
