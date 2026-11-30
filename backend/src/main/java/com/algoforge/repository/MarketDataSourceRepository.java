package com.algoforge.repository;

import com.algoforge.entity.MarketDataSourceEntity;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MarketDataSourceRepository extends JpaRepository<MarketDataSourceEntity, Long> {

    Optional<MarketDataSourceEntity> findByExternalUuid(UUID externalUuid);

    Optional<MarketDataSourceEntity> findBySourceCode(String sourceCode);

    List<MarketDataSourceEntity> findByIsActiveTrueOrderByPriorityAsc();
}
