package com.algoforge.repository;

import com.algoforge.entity.TwoFactorCredentialEntity;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TwoFactorCredentialRepository extends JpaRepository<TwoFactorCredentialEntity, Long> {

    Optional<TwoFactorCredentialEntity> findByExternalUuid(UUID externalUuid);

    Optional<TwoFactorCredentialEntity> findByUser_Id(Long userId);
}
