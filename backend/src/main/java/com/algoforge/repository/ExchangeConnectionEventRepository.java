package com.algoforge.repository;

import com.algoforge.entity.ExchangeConnectionEventEntity;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ExchangeConnectionEventRepository extends JpaRepository<ExchangeConnectionEventEntity, Long> {

    List<ExchangeConnectionEventEntity> findByExchange_IdOrderByOccurredAtUtcDesc(Long exchangeId);

    List<ExchangeConnectionEventEntity> findByExchangeAccount_Id(Long exchangeAccountId);
}
