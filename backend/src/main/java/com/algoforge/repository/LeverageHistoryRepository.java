package com.algoforge.repository;

import com.algoforge.entity.LeverageHistoryEntity;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LeverageHistoryRepository extends JpaRepository<LeverageHistoryEntity, Long> {

    List<LeverageHistoryEntity> findByPortfolio_IdOrderByRecordedAtUtcDesc(Long portfolioId);

    List<LeverageHistoryEntity> findByInstrument_Id(Long instrumentId);

    List<LeverageHistoryEntity> findByPosition_Id(Long positionId);

    List<LeverageHistoryEntity> findByPaperPosition_Id(Long paperPositionId);
}
