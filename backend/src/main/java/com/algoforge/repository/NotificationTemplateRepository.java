package com.algoforge.repository;

import com.algoforge.entity.NotificationTemplateEntity;
import com.algoforge.enums.NotificationCategory;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NotificationTemplateRepository extends JpaRepository<NotificationTemplateEntity, Long> {

    Optional<NotificationTemplateEntity> findByExternalUuid(UUID externalUuid);

    Optional<NotificationTemplateEntity> findByTemplateCode(String templateCode);

    List<NotificationTemplateEntity> findByCategoryAndIsActive(NotificationCategory category, Boolean isActive);
}
