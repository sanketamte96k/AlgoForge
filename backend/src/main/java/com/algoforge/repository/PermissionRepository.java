package com.algoforge.repository;

import com.algoforge.entity.PermissionEntity;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PermissionRepository extends JpaRepository<PermissionEntity, Long> {

    Optional<PermissionEntity> findByExternalUuid(UUID externalUuid);

    Optional<PermissionEntity> findByPermCode(String permCode);

    List<PermissionEntity> findByCategory(String category);

    List<PermissionEntity> findAllByOrderByCategoryAscPermCodeAsc();
}
