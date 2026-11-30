package com.algoforge.repository;

import com.algoforge.entity.ExchangeAccountEntity;
import com.algoforge.enums.ExchangeConnectionStatus;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ExchangeAccountRepository extends JpaRepository<ExchangeAccountEntity, Long> {

    Optional<ExchangeAccountEntity> findByExternalUuid(UUID externalUuid);

    List<ExchangeAccountEntity> findByUser_IdAndConnectionStatus(
        Long userId,
        ExchangeConnectionStatus connectionStatus
    );

    Optional<ExchangeAccountEntity> findByUser_IdAndExchange_IdAndAccountLabel(
        Long userId,
        Long exchangeId,
        String accountLabel
    );

    List<ExchangeAccountEntity> findByExchange_Id(Long exchangeId);
}
