package com.algoforge.repository;

import com.algoforge.entity.UserEntity;
import com.algoforge.enums.AccountStatus;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRepository extends JpaRepository<UserEntity, Long> {

    Optional<UserEntity> findByExternalUuid(UUID externalUuid);

    Optional<UserEntity> findByEmail(String email);

    Optional<UserEntity> findByUsername(String username);

    boolean existsByEmail(String email);

    boolean existsByUsername(String username);

    List<UserEntity> findByAccountStatus(AccountStatus accountStatus);

    Page<UserEntity> findByAccountStatusOrderByIdAsc(AccountStatus accountStatus, Pageable pageable);
}
