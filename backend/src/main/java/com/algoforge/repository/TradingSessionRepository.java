package com.algoforge.repository;

import com.algoforge.entity.TradingSessionEntity;
import com.algoforge.enums.LiveSessionStatus;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TradingSessionRepository extends JpaRepository<TradingSessionEntity, Long> {

    Optional<TradingSessionEntity> findByExternalUuid(UUID externalUuid);

    List<TradingSessionEntity> findByExchangeAccount_IdAndSessionStatus(
        Long exchangeAccountId,
        LiveSessionStatus sessionStatus
    );

    List<TradingSessionEntity> findByPortfolio_Id(Long portfolioId);
}
