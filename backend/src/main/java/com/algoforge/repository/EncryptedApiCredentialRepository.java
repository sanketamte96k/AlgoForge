package com.algoforge.repository;

import com.algoforge.entity.EncryptedApiCredentialEntity;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EncryptedApiCredentialRepository extends JpaRepository<EncryptedApiCredentialEntity, Long> {

    Optional<EncryptedApiCredentialEntity> findByExternalUuid(UUID externalUuid);

    List<EncryptedApiCredentialEntity> findByExchangeAccount_IdAndIsActiveTrue(Long exchangeAccountId);

    Optional<EncryptedApiCredentialEntity> findByExchangeAccount_IdAndKeyAlias(
        Long exchangeAccountId,
        String keyAlias
    );
}
