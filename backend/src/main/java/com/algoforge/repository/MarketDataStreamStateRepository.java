package com.algoforge.repository;

import com.algoforge.entity.MarketDataStreamStateEntity;
import com.algoforge.enums.MarketDataChannelType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MarketDataStreamStateRepository extends JpaRepository<MarketDataStreamStateEntity, Long> {

    Optional<MarketDataStreamStateEntity> findByExchange_IdAndInstrument_IdAndChannelTypeAndTimeframeCode(
        Long exchangeId,
        Long instrumentId,
        MarketDataChannelType channelType,
        String timeframeCode
    );

    @Query("""
        SELECT mdss
          FROM MarketDataStreamStateEntity mdss
          JOIN FETCH mdss.exchange e
          JOIN FETCH mdss.instrument i
         WHERE e.exchangeCode = :exchangeCode
           AND mdss.channelType = :channelType
         ORDER BY i.symbol ASC, mdss.timeframeCode ASC
        """)
    List<MarketDataStreamStateEntity> findByExchangeCodeAndChannelType(
        @Param("exchangeCode") String exchangeCode,
        @Param("channelType") MarketDataChannelType channelType
    );
}
