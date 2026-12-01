package com.algoforge.repository;

import com.algoforge.entity.TradingSessionEntity;
import com.algoforge.enums.LiveSessionStatus;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TradingSessionRepository extends JpaRepository<TradingSessionEntity, Long> {

    Optional<TradingSessionEntity> findByExternalUuid(UUID externalUuid);

    List<TradingSessionEntity> findByExchangeAccount_IdAndSessionStatus(
        Long exchangeAccountId,
        LiveSessionStatus sessionStatus
    );

    Slice<TradingSessionEntity> findByExchangeAccount_IdAndSessionStatusOrderByIdDesc(
        Long exchangeAccountId,
        LiveSessionStatus sessionStatus,
        Pageable pageable
    );

    List<TradingSessionEntity> findByPortfolio_Id(Long portfolioId);

    Page<TradingSessionEntity> findByPortfolio_IdOrderByCreatedAtUtcDescIdDesc(Long portfolioId, Pageable pageable);
}
