package com.algoforge.repository;

import com.algoforge.entity.ServiceHealthEventEntity;
import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ServiceHealthEventRepository extends JpaRepository<ServiceHealthEventEntity, Long> {

    /**
     * @deprecated Unbounded health check history; use
     *     {@link #findByComponentNameOrderByCheckedAtUtcDescIdDesc(String, Pageable)}
     *     or {@link #findSliceByComponentBeforeCursor(String, Instant, Long, Pageable)} instead.
     */
    @Deprecated(since = "16.4.1.2")
    List<ServiceHealthEventEntity> findByComponentNameOrderByCheckedAtUtcDesc(String componentName);

    Slice<ServiceHealthEventEntity> findByComponentNameOrderByCheckedAtUtcDescIdDesc(
        String componentName,
        Pageable pageable
    );

    @Query("""
        SELECT she
          FROM ServiceHealthEventEntity she
         WHERE she.componentName = :componentName
           AND (
               she.checkedAtUtc < :cursorCheckedAtUtc
               OR (she.checkedAtUtc = :cursorCheckedAtUtc AND she.id < :cursorId)
           )
         ORDER BY she.checkedAtUtc DESC, she.id DESC
        """)
    Slice<ServiceHealthEventEntity> findSliceByComponentBeforeCursor(
        @Param("componentName") String componentName,
        @Param("cursorCheckedAtUtc") Instant cursorCheckedAtUtc,
        @Param("cursorId") Long cursorId,
        Pageable pageable
    );
}
