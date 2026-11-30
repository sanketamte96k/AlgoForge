package com.algoforge.repository;

import com.algoforge.entity.RolePermissionEntity;
import com.algoforge.entity.RolePermissionId;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RolePermissionRepository extends JpaRepository<RolePermissionEntity, RolePermissionId> {

    List<RolePermissionEntity> findByIdRoleId(Long roleId);

    List<RolePermissionEntity> findByIdPermissionId(Long permissionId);
}
