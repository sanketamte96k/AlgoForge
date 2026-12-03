package com.algoforge.repository;

import com.algoforge.entity.UserEntity;
import com.algoforge.enums.AccountStatus;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserRepository extends JpaRepository<UserEntity, Long> {

    Optional<UserEntity> findByExternalUuid(UUID externalUuid);

    Optional<UserEntity> findByEmail(String email);

    Optional<UserEntity> findByUsername(String username);

    boolean existsByEmail(String email);

    boolean existsByUsername(String username);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM UserEntity u WHERE u.id = :id")
    Optional<UserEntity> findByIdForUpdate(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM UserEntity u WHERE u.externalUuid = :externalUuid")
    Optional<UserEntity> findByExternalUuidForUpdate(@Param("externalUuid") UUID externalUuid);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM UserEntity u WHERE u.username = :username OR u.email = :email")
    Optional<UserEntity> findByUsernameOrEmailForUpdate(
        @Param("username") String username,
        @Param("email") String email
    );

    List<UserEntity> findByAccountStatus(AccountStatus accountStatus);

    Page<UserEntity> findByAccountStatusOrderByIdAsc(AccountStatus accountStatus, Pageable pageable);

    Page<UserEntity> findAllByOrderByIdAsc(Pageable pageable);
}
