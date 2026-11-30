package com.algoforge.repository;

import com.algoforge.entity.TradingFeeScheduleEntity;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TradingFeeScheduleRepository extends JpaRepository<TradingFeeScheduleEntity, Long> {

    Optional<TradingFeeScheduleEntity> findByExternalUuid(UUID externalUuid);

    List<TradingFeeScheduleEntity> findByExchange_IdAndInstrument_IdAndEffectiveToUtcIsNull(
        Long exchangeId,
        Long instrumentId
    );

    List<TradingFeeScheduleEntity> findByExchange_IdAndInstrument_IdIsNullAndEffectiveToUtcIsNull(Long exchangeId);

    List<TradingFeeScheduleEntity> findByInstrument_Id(Long instrumentId);
}
