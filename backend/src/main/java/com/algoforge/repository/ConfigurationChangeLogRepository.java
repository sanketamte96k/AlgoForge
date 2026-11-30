package com.algoforge.repository;

import com.algoforge.entity.ConfigurationChangeLogEntity;
import com.algoforge.enums.ConfigChangeDomain;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ConfigurationChangeLogRepository extends JpaRepository<ConfigurationChangeLogEntity, Long> {

    Optional<ConfigurationChangeLogEntity> findByExternalUuid(UUID externalUuid);

    List<ConfigurationChangeLogEntity> findByConfigDomainOrderByChangedAtUtcDesc(ConfigChangeDomain configDomain);

    List<ConfigurationChangeLogEntity> findByChangedByUser_Id(Long changedByUserId);
}
