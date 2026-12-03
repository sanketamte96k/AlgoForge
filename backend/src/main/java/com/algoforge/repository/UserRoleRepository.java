package com.algoforge.repository;

import com.algoforge.entity.UserRoleEntity;
import com.algoforge.entity.UserRoleId;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserRoleRepository extends JpaRepository<UserRoleEntity, UserRoleId> {

    @Query("SELECT ur.role.roleCode FROM UserRoleEntity ur WHERE ur.user.id = :userId ORDER BY ur.role.id ASC")
    List<String> findRoleCodesByUserId(@Param("userId") Long userId);

    List<UserRoleEntity> findByIdUserId(Long userId);

    List<UserRoleEntity> findByIdRoleId(Long roleId);

    List<UserRoleEntity> findByGrantedBy_Id(Long grantedByUserId);
}
