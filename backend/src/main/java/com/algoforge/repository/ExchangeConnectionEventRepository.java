package com.algoforge.repository;

import com.algoforge.entity.ExchangeConnectionEventEntity;
import com.algoforge.enums.ExchangeChannelConnectionState;
import com.algoforge.enums.ExchangeChannelType;
import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ExchangeConnectionEventRepository extends JpaRepository<ExchangeConnectionEventEntity, Long> {

    /**
     * @deprecated Unbounded exchange connection log; use
     *     {@link #findByExchange_IdOrderByOccurredAtUtcDescIdDesc(Long, Pageable)}
     *     or {@link #findSliceByExchangeBeforeCursor(Long, Instant, Long, Pageable)} instead.
     */
    @Deprecated(since = "16.4.1.2")
    List<ExchangeConnectionEventEntity> findByExchange_IdOrderByOccurredAtUtcDesc(Long exchangeId);

    Slice<ExchangeConnectionEventEntity> findByExchange_IdOrderByOccurredAtUtcDescIdDesc(
        Long exchangeId,
        Pageable pageable
    );

    @Query("""
        SELECT ece
          FROM ExchangeConnectionEventEntity ece
         WHERE ece.exchange.id = :exchangeId
           AND (
               ece.occurredAtUtc < :cursorOccurredAtUtc
               OR (ece.occurredAtUtc = :cursorOccurredAtUtc AND ece.id < :cursorId)
           )
         ORDER BY ece.occurredAtUtc DESC, ece.id DESC
        """)
    Slice<ExchangeConnectionEventEntity> findSliceByExchangeBeforeCursor(
        @Param("exchangeId") Long exchangeId,
        @Param("cursorOccurredAtUtc") Instant cursorOccurredAtUtc,
        @Param("cursorId") Long cursorId,
        Pageable pageable
    );

    /**
     * @deprecated Unbounded exchange account connection log; use
     *     {@link #findByExchangeAccount_IdOrderByOccurredAtUtcDescIdDesc(Long, Pageable)} instead.
     */
    @Deprecated(since = "16.4.1.2")
    List<ExchangeConnectionEventEntity> findByExchangeAccount_Id(Long exchangeAccountId);

    Slice<ExchangeConnectionEventEntity> findByExchangeAccount_IdOrderByOccurredAtUtcDescIdDesc(
        Long exchangeAccountId,
        Pageable pageable
    );

    @Query("""
        SELECT ece
          FROM ExchangeConnectionEventEntity ece
         WHERE (:exchangeId IS NULL OR ece.exchange.id = :exchangeId)
           AND (:exchangeAccountId IS NULL OR ece.exchangeAccount.id = :exchangeAccountId)
           AND (:channelType IS NULL OR ece.channelType = :channelType)
           AND (:connectionState IS NULL OR ece.connectionState = :connectionState)
           AND (:fromUtc IS NULL OR ece.occurredAtUtc >= :fromUtc)
           AND (:toUtc IS NULL OR ece.occurredAtUtc <= :toUtc)
         ORDER BY ece.occurredAtUtc DESC, ece.id DESC
        """)
    Page<ExchangeConnectionEventEntity> findFilteredConnectionEvents(
        @Param("exchangeId") Long exchangeId,
        @Param("exchangeAccountId") Long exchangeAccountId,
        @Param("channelType") ExchangeChannelType channelType,
        @Param("connectionState") ExchangeChannelConnectionState connectionState,
        @Param("fromUtc") Instant fromUtc,
        @Param("toUtc") Instant toUtc,
        Pageable pageable
    );
}
