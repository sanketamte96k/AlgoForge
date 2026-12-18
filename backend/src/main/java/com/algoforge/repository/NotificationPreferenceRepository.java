package com.algoforge.repository;

import com.algoforge.entity.NotificationPreferenceEntity;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface NotificationPreferenceRepository extends JpaRepository<NotificationPreferenceEntity, Long> {

    Optional<NotificationPreferenceEntity> findByUser_IdAndEventSource(Long userId, String eventSource);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        SELECT np
          FROM NotificationPreferenceEntity np
         WHERE np.user.id = :userId
           AND np.eventSource = :eventSource
        """)
    Optional<NotificationPreferenceEntity> findByUserIdAndEventSourceForUpdate(
        @Param("userId") Long userId,
        @Param("eventSource") String eventSource
    );

    List<NotificationPreferenceEntity> findByUser_Id(Long userId);

    List<NotificationPreferenceEntity> findByUser_IdOrderByEventSourceAscIdAsc(Long userId);
}
