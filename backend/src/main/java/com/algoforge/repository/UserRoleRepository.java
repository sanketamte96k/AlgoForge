package com.algoforge.repository;

import com.algoforge.entity.UserRoleEntity;
import com.algoforge.entity.UserRoleId;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRoleRepository extends JpaRepository<UserRoleEntity, UserRoleId> {

    List<UserRoleEntity> findByIdUserId(Long userId);

    List<UserRoleEntity> findByIdRoleId(Long roleId);

    List<UserRoleEntity> findByGrantedBy_Id(Long grantedByUserId);
}
