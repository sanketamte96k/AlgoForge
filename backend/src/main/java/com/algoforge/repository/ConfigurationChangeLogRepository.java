package com.algoforge.repository;

import com.algoforge.entity.ConfigurationChangeLogEntity;
import com.algoforge.enums.ConfigChangeDomain;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ConfigurationChangeLogRepository extends JpaRepository<ConfigurationChangeLogEntity, Long> {

    Optional<ConfigurationChangeLogEntity> findByExternalUuid(UUID externalUuid);

    List<ConfigurationChangeLogEntity> findByConfigDomainOrderByChangedAtUtcDesc(ConfigChangeDomain configDomain);

    Page<ConfigurationChangeLogEntity> findByConfigDomainOrderByChangedAtUtcDescIdDesc(
        ConfigChangeDomain configDomain,
        Pageable pageable
    );

    List<ConfigurationChangeLogEntity> findByChangedByUser_Id(Long changedByUserId);

    Slice<ConfigurationChangeLogEntity> findByChangedByUser_IdOrderByChangedAtUtcDescIdDesc(
        Long changedByUserId,
        Pageable pageable
    );
}
