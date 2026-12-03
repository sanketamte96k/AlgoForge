package com.algoforge.repository;

import com.algoforge.entity.RolePermissionEntity;
import com.algoforge.entity.RolePermissionId;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RolePermissionRepository extends JpaRepository<RolePermissionEntity, RolePermissionId> {

    @Query("""
        SELECT DISTINCT p.permCode
          FROM UserRoleEntity ur
          JOIN RolePermissionEntity rp ON rp.role.id = ur.role.id
          JOIN rp.permission p
         WHERE ur.user.id = :userId
         ORDER BY p.permCode ASC
        """)
    List<String> findPermissionCodesByUserId(@Param("userId") Long userId);

    @Query("""
        SELECT DISTINCT p.permCode
          FROM RolePermissionEntity rp
          JOIN rp.permission p
         WHERE rp.role.id = :roleId
         ORDER BY p.permCode ASC
        """)
    List<String> findPermissionCodesByRoleId(@Param("roleId") Long roleId);

    List<RolePermissionEntity> findByIdRoleId(Long roleId);

    List<RolePermissionEntity> findByIdPermissionId(Long permissionId);
}
