package com.algoforge.repository;

import com.algoforge.entity.PortfolioEntity;
import com.algoforge.enums.AccountScope;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PortfolioRepository extends JpaRepository<PortfolioEntity, Long> {

    Optional<PortfolioEntity> findByExternalUuid(UUID externalUuid);

    Optional<PortfolioEntity> findByUser_IdAndAccountScopeAndPortfolioName(
        Long userId,
        AccountScope accountScope,
        String portfolioName
    );

    List<PortfolioEntity> findByUser_IdAndAccountScope(Long userId, AccountScope accountScope);

    List<PortfolioEntity> findByExchangeAccount_Id(Long exchangeAccountId);
}
