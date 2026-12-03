package com.algoforge.repository;

import com.algoforge.entity.RoleEntity;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RoleRepository extends JpaRepository<RoleEntity, Long> {

    Optional<RoleEntity> findByExternalUuid(UUID externalUuid);

    Optional<RoleEntity> findByRoleCode(String roleCode);

    List<RoleEntity> findAllByOrderByIdAsc();
}
