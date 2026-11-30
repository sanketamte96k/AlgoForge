package com.algoforge.repository;

import com.algoforge.entity.ExchangeOrderMappingEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ExchangeOrderMappingRepository extends JpaRepository<ExchangeOrderMappingEntity, Long> {

    Optional<ExchangeOrderMappingEntity> findByOrder_Id(Long orderId);

    Optional<ExchangeOrderMappingEntity> findByExchangeAccount_IdAndExchangeOrderId(
        Long exchangeAccountId,
        String exchangeOrderId
    );

    Optional<ExchangeOrderMappingEntity> findByExchangeAccount_IdAndClientOrderId(
        Long exchangeAccountId,
        String clientOrderId
    );

    List<ExchangeOrderMappingEntity> findByExchangeOrderId(String exchangeOrderId);
}
