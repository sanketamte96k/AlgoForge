package com.algoforge.repository;

import com.algoforge.entity.ServiceHealthEventEntity;
import com.algoforge.enums.ServiceHealthStatus;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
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

    Optional<ServiceHealthEventEntity> findTopByComponentNameOrderByCheckedAtUtcDescIdDesc(String componentName);

    @Query("""
        SELECT she
          FROM ServiceHealthEventEntity she
         WHERE (:componentName IS NULL OR she.componentName = :componentName)
           AND (:healthStatus IS NULL OR she.healthStatus = :healthStatus)
           AND (:fromUtc IS NULL OR she.checkedAtUtc >= :fromUtc)
           AND (:toUtc IS NULL OR she.checkedAtUtc <= :toUtc)
         ORDER BY she.checkedAtUtc DESC, she.id DESC
        """)
    Page<ServiceHealthEventEntity> findFilteredHealthEvents(
        @Param("componentName") String componentName,
        @Param("healthStatus") ServiceHealthStatus healthStatus,
        @Param("fromUtc") Instant fromUtc,
        @Param("toUtc") Instant toUtc,
        Pageable pageable
    );

    @Query("""
        SELECT she
          FROM ServiceHealthEventEntity she
         WHERE NOT EXISTS (
             SELECT 1
               FROM ServiceHealthEventEntity newer
              WHERE newer.componentName = she.componentName
                AND (
                    newer.checkedAtUtc > she.checkedAtUtc
                    OR (newer.checkedAtUtc = she.checkedAtUtc AND newer.id > she.id)
                )
         )
         ORDER BY she.componentName ASC, she.id DESC
        """)
    Page<ServiceHealthEventEntity> findLatestPerComponent(Pageable pageable);
}
