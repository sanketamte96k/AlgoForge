package com.algoforge.repository;

import com.algoforge.entity.FundingRateRecordEntity;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface FundingRateRecordRepository extends JpaRepository<FundingRateRecordEntity, Long> {

    Optional<FundingRateRecordEntity> findByExchange_IdAndInstrument_IdAndFundingTimestampUtc(
        Long exchangeId,
        Long instrumentId,
        Instant fundingTimestampUtc
    );

    /**
     * @deprecated Unbounded funding rate history; use
     *     {@link #findByInstrument_IdOrderByFundingTimestampUtcDescIdDesc(Long, Pageable)}
     *     or {@link #findSliceBeforeCursor(Long, Instant, Long, Pageable)} instead.
     */
    @Deprecated(since = "16.4.1.2")
    List<FundingRateRecordEntity> findByInstrument_IdOrderByFundingTimestampUtcDesc(Long instrumentId);

    Slice<FundingRateRecordEntity> findByInstrument_IdOrderByFundingTimestampUtcDescIdDesc(
        Long instrumentId,
        Pageable pageable
    );

    @Query("""
        SELECT fr
          FROM FundingRateRecordEntity fr
         WHERE fr.instrument.id = :instrumentId
           AND (
               fr.fundingTimestampUtc < :cursorFundingTimestampUtc
               OR (fr.fundingTimestampUtc = :cursorFundingTimestampUtc AND fr.id < :cursorId)
           )
         ORDER BY fr.fundingTimestampUtc DESC, fr.id DESC
        """)
    Slice<FundingRateRecordEntity> findSliceBeforeCursor(
        @Param("instrumentId") Long instrumentId,
        @Param("cursorFundingTimestampUtc") Instant cursorFundingTimestampUtc,
        @Param("cursorId") Long cursorId,
        Pageable pageable
    );

    /**
     * @deprecated Unbounded source scan; use {@link #findByMarketDataSource_IdOrderByIdDesc(Long, Pageable)}.
     */
    @Deprecated(since = "16.4.1.2")
    List<FundingRateRecordEntity> findByMarketDataSource_Id(Long marketDataSourceId);

    Slice<FundingRateRecordEntity> findByMarketDataSource_IdOrderByIdDesc(Long marketDataSourceId, Pageable pageable);
}
