package com.algoforge.repository;

import com.algoforge.entity.PortfolioEntity;
import com.algoforge.enums.AccountScope;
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

public interface PortfolioRepository extends JpaRepository<PortfolioEntity, Long> {

    Optional<PortfolioEntity> findByExternalUuid(UUID externalUuid);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM PortfolioEntity p WHERE p.id = :id")
    Optional<PortfolioEntity> findByIdForUpdate(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM PortfolioEntity p WHERE p.externalUuid = :externalUuid")
    Optional<PortfolioEntity> findByExternalUuidForUpdate(@Param("externalUuid") UUID externalUuid);

    Optional<PortfolioEntity> findByUser_IdAndAccountScopeAndPortfolioName(
        Long userId,
        AccountScope accountScope,
        String portfolioName
    );

    boolean existsByUser_IdAndAccountScopeAndPortfolioName(
        Long userId,
        AccountScope accountScope,
        String portfolioName
    );

    List<PortfolioEntity> findByUser_IdAndAccountScope(Long userId, AccountScope accountScope);

    Page<PortfolioEntity> findByUser_IdOrderByUpdatedAtUtcDescIdDesc(Long userId, Pageable pageable);

    Page<PortfolioEntity> findByUser_IdAndAccountScopeOrderByUpdatedAtUtcDescIdDesc(
        Long userId,
        AccountScope accountScope,
        Pageable pageable
    );

    Page<PortfolioEntity> findAllByOrderByUpdatedAtUtcDescIdDesc(Pageable pageable);

    Page<PortfolioEntity> findByAccountScopeOrderByUpdatedAtUtcDescIdDesc(AccountScope accountScope, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM PortfolioEntity p WHERE p.accountScope = :scope ORDER BY p.id ASC")
    List<PortfolioEntity> findByAccountScopeOrderByIdAscForUpdate(@Param("scope") AccountScope scope);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM PortfolioEntity p ORDER BY p.id ASC")
    List<PortfolioEntity> findAllOrderByIdAscForUpdate();

    List<PortfolioEntity> findByExchangeAccount_Id(Long exchangeAccountId);
}
