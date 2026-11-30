package com.algoforge.repository;

import com.algoforge.entity.NotificationPreferenceEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NotificationPreferenceRepository extends JpaRepository<NotificationPreferenceEntity, Long> {

    Optional<NotificationPreferenceEntity> findByUser_IdAndEventSource(Long userId, String eventSource);

    List<NotificationPreferenceEntity> findByUser_Id(Long userId);
}
