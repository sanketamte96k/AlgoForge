package com.algoforge.repository;

import com.algoforge.entity.ExchangeEntity;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ExchangeRepository extends JpaRepository<ExchangeEntity, Long> {

    Optional<ExchangeEntity> findByExternalUuid(UUID externalUuid);

    Optional<ExchangeEntity> findByExchangeCode(String exchangeCode);

    List<ExchangeEntity> findByIsActiveTrue();
}
