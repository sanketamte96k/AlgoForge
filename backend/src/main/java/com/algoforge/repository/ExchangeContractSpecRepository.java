package com.algoforge.repository;

import com.algoforge.entity.ExchangeContractSpecEntity;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ExchangeContractSpecRepository extends JpaRepository<ExchangeContractSpecEntity, Long> {

    Optional<ExchangeContractSpecEntity> findByExternalUuid(UUID externalUuid);

    List<ExchangeContractSpecEntity> findByExchange_IdAndInstrument_IdAndEffectiveToUtcIsNull(
        Long exchangeId,
        Long instrumentId
    );

    List<ExchangeContractSpecEntity> findByInstrument_Id(Long instrumentId);

    Optional<ExchangeContractSpecEntity> findByExchange_IdAndInstrument_IdAndExchangeSymbolAndEffectiveFromUtc(
        Long exchangeId,
        Long instrumentId,
        String exchangeSymbol,
        Instant effectiveFromUtc
    );
}
