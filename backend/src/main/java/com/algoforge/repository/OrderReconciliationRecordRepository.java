package com.algoforge.repository;

import com.algoforge.entity.OrderReconciliationRecordEntity;
import com.algoforge.enums.ReconciliationStatus;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrderReconciliationRecordRepository extends JpaRepository<OrderReconciliationRecordEntity, Long> {

    Optional<OrderReconciliationRecordEntity> findByExternalUuid(UUID externalUuid);

    List<OrderReconciliationRecordEntity> findByReconciliationStatusAndExchangeAccount_IdOrderByDetectedAtUtcAsc(
        ReconciliationStatus reconciliationStatus,
        Long exchangeAccountId
    );

    Page<OrderReconciliationRecordEntity> findByReconciliationStatusAndExchangeAccount_IdOrderByDetectedAtUtcAscIdAsc(
        ReconciliationStatus reconciliationStatus,
        Long exchangeAccountId,
        Pageable pageable
    );

    List<OrderReconciliationRecordEntity> findByOrder_Id(Long orderId);

    Slice<OrderReconciliationRecordEntity> findByOrder_IdOrderByDetectedAtUtcDescIdDesc(
        Long orderId,
        Pageable pageable
    );
}
