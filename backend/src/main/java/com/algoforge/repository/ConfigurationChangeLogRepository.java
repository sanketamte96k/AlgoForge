package com.algoforge.repository;

import com.algoforge.entity.ConfigurationChangeLogEntity;
import com.algoforge.enums.ConfigChangeDomain;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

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

    @Query("""
        SELECT ccl
          FROM ConfigurationChangeLogEntity ccl
         WHERE (:configDomain IS NULL OR ccl.configDomain = :configDomain)
           AND (:targetTable IS NULL OR ccl.targetTable = :targetTable)
           AND (:targetRecordId IS NULL OR ccl.targetRecordId = :targetRecordId)
           AND (:changedByUserId IS NULL OR ccl.changedByUser.id = :changedByUserId)
           AND (:twoFactorVerified IS NULL OR ccl.twoFactorVerified = :twoFactorVerified)
           AND (:fromUtc IS NULL OR ccl.changedAtUtc >= :fromUtc)
           AND (:toUtc IS NULL OR ccl.changedAtUtc <= :toUtc)
         ORDER BY ccl.changedAtUtc DESC, ccl.id DESC
        """)
    Page<ConfigurationChangeLogEntity> findFilteredConfigurationChanges(
        @Param("configDomain") ConfigChangeDomain configDomain,
        @Param("targetTable") String targetTable,
        @Param("targetRecordId") Long targetRecordId,
        @Param("changedByUserId") Long changedByUserId,
        @Param("twoFactorVerified") Boolean twoFactorVerified,
        @Param("fromUtc") Instant fromUtc,
        @Param("toUtc") Instant toUtc,
        Pageable pageable
    );
}
