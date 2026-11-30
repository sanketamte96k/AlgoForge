package com.algoforge.repository;

import com.algoforge.entity.RecoveryCodeEntity;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RecoveryCodeRepository extends JpaRepository<RecoveryCodeEntity, Long> {

    List<RecoveryCodeEntity> findByUser_IdAndUsedAtUtcIsNull(Long userId);

    Optional<RecoveryCodeEntity> findByUser_IdAndCodeHash(Long userId, String codeHash);

    List<RecoveryCodeEntity> findByTwoFactorCredential_Id(Long twoFactorCredentialId);
}
