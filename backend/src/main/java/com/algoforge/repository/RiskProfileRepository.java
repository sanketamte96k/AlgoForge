package com.algoforge.repository;

import com.algoforge.entity.RiskProfileEntity;
import com.algoforge.enums.TradingMode;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RiskProfileRepository extends JpaRepository<RiskProfileEntity, Long> {

    Optional<RiskProfileEntity> findByExternalUuid(UUID externalUuid);

    Optional<RiskProfileEntity> findByUser_IdAndProfileCodeAndTradingMode(
        Long userId,
        String profileCode,
        TradingMode tradingMode
    );

    List<RiskProfileEntity> findByUser_IdAndTradingMode(Long userId, TradingMode tradingMode);
}
