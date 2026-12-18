package com.algoforge.repository;

import com.algoforge.entity.ExchangeContractSpecEntity;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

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

    @Query("""
        SELECT ecs
          FROM ExchangeContractSpecEntity ecs
          JOIN FETCH ecs.exchange e
          JOIN FETCH ecs.instrument i
         WHERE e.exchangeCode = :exchangeCode
           AND ecs.effectiveToUtc IS NULL
           AND i.isSupported = TRUE
           AND i.symbol IN :symbols
         ORDER BY i.symbol ASC, ecs.effectiveFromUtc DESC
        """)
    List<ExchangeContractSpecEntity> findActiveSpecsForExchangeAndSymbols(
        @Param("exchangeCode") String exchangeCode,
        @Param("symbols") List<String> symbols
    );

    @Query("""
        SELECT ecs
          FROM ExchangeContractSpecEntity ecs
          JOIN FETCH ecs.exchange e
          JOIN FETCH ecs.instrument i
         WHERE e.exchangeCode = :exchangeCode
           AND ecs.effectiveToUtc IS NULL
           AND i.symbol = :symbol
         ORDER BY ecs.effectiveFromUtc DESC
        """)
    List<ExchangeContractSpecEntity> findActiveSpecsForExchangeAndSymbol(
        @Param("exchangeCode") String exchangeCode,
        @Param("symbol") String symbol
    );
}
