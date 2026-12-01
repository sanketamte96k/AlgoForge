package com.algoforge.repository;

import com.algoforge.entity.OrderFillEntity;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrderFillRepository extends JpaRepository<OrderFillEntity, Long> {

    Optional<OrderFillEntity> findByExternalUuid(UUID externalUuid);

    Optional<OrderFillEntity> findByExchangeAccount_IdAndExchangeFillId(
        Long exchangeAccountId,
        String exchangeFillId
    );

    Optional<OrderFillEntity> findByIdempotencyKey(String idempotencyKey);

    /**
     * @deprecated Unbounded fill scan; use {@link #findByOrder_IdOrderByFilledAtUtcAscIdAsc(Long, Pageable)}.
     */
    @Deprecated(since = "16.4.1.2")
    List<OrderFillEntity> findByOrder_IdOrderByFilledAtUtcAsc(Long orderId);

    Slice<OrderFillEntity> findByOrder_IdOrderByFilledAtUtcAscIdAsc(Long orderId, Pageable pageable);
}
