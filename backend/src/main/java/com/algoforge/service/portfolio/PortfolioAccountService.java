package com.algoforge.service.portfolio;

import com.algoforge.common.api.PagedData;
import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.exception.DuplicateResourceException;
import com.algoforge.common.exception.ResourceNotFoundException;
import com.algoforge.common.exception.UnauthorizedOperationException;
import com.algoforge.common.mapping.MappingSupport;
import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.entity.ExchangeAccountEntity;
import com.algoforge.entity.PortfolioBalanceEntity;
import com.algoforge.entity.PortfolioEntity;
import com.algoforge.entity.UserEntity;
import com.algoforge.enums.AccountScope;
import com.algoforge.enums.AuditActorType;
import com.algoforge.enums.SecurityEventOutcome;
import com.algoforge.enums.SecurityEventSeverity;
import com.algoforge.repository.ExchangeAccountRepository;
import com.algoforge.repository.PortfolioBalanceRepository;
import com.algoforge.repository.PortfolioRepository;
import com.algoforge.repository.PortfolioTransactionRepository;
import com.algoforge.repository.UserRepository;
import com.algoforge.service.audit.SecurityAuditService;
import com.algoforge.service.identity.RbacConstants;
import com.algoforge.service.portfolio.dto.PortfolioDtos.CreatePortfolioRequest;
import com.algoforge.service.portfolio.dto.PortfolioDtos.PortfolioResponse;
import com.algoforge.service.portfolio.dto.PortfolioDtos.UpdatePortfolioMetadataRequest;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Portfolio account lifecycle service enforcing strict {@code PAPER}/{@code LIVE} separation,
 * UUIDv7 external identifiers, owner/RBAC authorization, exchange-account ownership validation,
 * and protection against destructive deletion when financial records exist.
 */
@Service
public class PortfolioAccountService {

    private static final int MAX_PAGE_SIZE = 100;

    private final PortfolioRepository portfolioRepository;
    private final PortfolioBalanceRepository portfolioBalanceRepository;
    private final PortfolioTransactionRepository portfolioTransactionRepository;
    private final UserRepository userRepository;
    private final ExchangeAccountRepository exchangeAccountRepository;
    private final SecurityAuditService securityAuditService;

    public PortfolioAccountService(
        PortfolioRepository portfolioRepository,
        PortfolioBalanceRepository portfolioBalanceRepository,
        PortfolioTransactionRepository portfolioTransactionRepository,
        UserRepository userRepository,
        ExchangeAccountRepository exchangeAccountRepository,
        SecurityAuditService securityAuditService
    ) {
        this.portfolioRepository = portfolioRepository;
        this.portfolioBalanceRepository = portfolioBalanceRepository;
        this.portfolioTransactionRepository = portfolioTransactionRepository;
        this.userRepository = userRepository;
        this.exchangeAccountRepository = exchangeAccountRepository;
        this.securityAuditService = securityAuditService;
    }

    @Transactional
    @PreAuthorize("hasAnyAuthority('PAPER_TRADE_EXECUTE','CREDENTIAL_MANAGE')")
    public PortfolioResponse createPortfolio(
        CreatePortfolioRequest request,
        Long actorUserId,
        Collection<? extends GrantedAuthority> authorities,
        String sourceIp,
        String correlationId
    ) {
        Set<String> perms = extractAuthorities(authorities);
        AccountScope scope = request.accountScope();
        requireScopeWritePermission(scope, perms);

        UserEntity owner = userRepository.findById(actorUserId)
            .orElseThrow(() -> new UnauthorizedOperationException("Authenticated user account was not found."));
        String cleanName = request.portfolioName().trim();
        String currency = PortfolioAccountingSupport.normalizeCurrency(request.reportingCurrency());

        if (portfolioRepository.existsByUser_IdAndAccountScopeAndPortfolioName(owner.getId(), scope, cleanName)) {
            throw new DuplicateResourceException(
                "DUPLICATE_PORTFOLIO",
                "Portfolio '" + cleanName + "' already exists in " + scope + " scope."
            );
        }

        ExchangeAccountEntity exchangeAccount = resolveAndValidateExchangeAccount(
            scope,
            request.exchangeAccountUuid(),
            owner.getId()
        );

        PortfolioEntity entity = new PortfolioEntity();
        entity.setExternalUuid(UuidV7Generator.generate());
        entity.setUser(owner);
        entity.setExchangeAccount(exchangeAccount);
        entity.setAccountScope(scope);
        entity.setPortfolioName(cleanName);
        entity.setReportingCurrency(currency);
        entity.setIsActive(Boolean.TRUE);
        PortfolioEntity saved = portfolioRepository.saveAndFlush(entity);

        // Initialize primary reporting-currency balance record atomically
        PortfolioBalanceEntity initBal = new PortfolioBalanceEntity();
        initBal.setPortfolio(saved);
        initBal.setCurrency(currency);
        initBal.setCashBalance(PortfolioAccountingSupport.ZERO_8);
        initBal.setLockedMargin(PortfolioAccountingSupport.ZERO_8);
        initBal.setAvailableBalance(PortfolioAccountingSupport.ZERO_8);
        initBal.setRealizedNetPnlCumulative(PortfolioAccountingSupport.ZERO_8);
        initBal.setUnrealizedGrossPnlCurrent(PortfolioAccountingSupport.ZERO_8);
        initBal.setTotalEquityCurrency(PortfolioAccountingSupport.ZERO_8);
        portfolioBalanceRepository.saveAndFlush(initBal);

        Map<String, Object> afterState = new LinkedHashMap<>();
        afterState.put("accountScope", scope.name());
        afterState.put("portfolioName", cleanName);
        afterState.put("reportingCurrency", currency);
        if (exchangeAccount != null) {
            afterState.put("exchangeAccountUuid", exchangeAccount.getExternalUuid().toString());
        }

        securityAuditService.recordSecurityAndAudit(
            owner,
            AuditActorType.USER,
            null,
            "PORTFOLIO_CREATED",
            scope == AccountScope.LIVE ? SecurityEventSeverity.WARNING : SecurityEventSeverity.INFO,
            SecurityEventOutcome.SUCCESS,
            "Portfolio",
            saved.getExternalUuid().toString(),
            "Created " + scope + " portfolio '" + cleanName + "' (" + currency + ")",
            null,
            afterState,
            sourceIp,
            PortfolioAccountingSupport.resolveCorrelationId(correlationId)
        );
        return PortfolioAccountingSupport.toPortfolioResponse(
            PortfolioAccountingSupport.initializePortfolio(saved), false
        );
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('PORTFOLIO_READ')")
    public PortfolioResponse getPortfolio(UUID portfolioUuid, Long actorUserId, boolean canAuditRead) {
        PortfolioEntity portfolio = portfolioRepository.findByExternalUuid(portfolioUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Portfolio was not found."));
        PortfolioAccountingSupport.enforceReadable(
            portfolio,
            actorUserId,
            canAuditRead,
            "You do not have permission to view another user's portfolio."
        );
        boolean hasFinancialRecords = portfolioTransactionRepository.existsByPortfolio_Id(portfolio.getId());
        return PortfolioAccountingSupport.toPortfolioResponse(
            PortfolioAccountingSupport.initializePortfolio(portfolio),
            hasFinancialRecords
        );
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('PORTFOLIO_READ')")
    public PagedData<PortfolioResponse> listPortfolios(
        AccountScope scopeFilter,
        Long actorUserId,
        boolean canAuditRead,
        Pageable pageable
    ) {
        Pageable bounded = clampPageable(pageable);
        Page<PortfolioEntity> page;
        if (canAuditRead) {
            page = scopeFilter == null
                ? portfolioRepository.findAllByOrderByUpdatedAtUtcDescIdDesc(bounded)
                : portfolioRepository.findByAccountScopeOrderByUpdatedAtUtcDescIdDesc(scopeFilter, bounded);
        } else {
            page = scopeFilter == null
                ? portfolioRepository.findByUser_IdOrderByUpdatedAtUtcDescIdDesc(actorUserId, bounded)
                : portfolioRepository.findByUser_IdAndAccountScopeOrderByUpdatedAtUtcDescIdDesc(
                    actorUserId, scopeFilter, bounded
                );
        }
        return PagedData.fromPage(page, p -> PortfolioAccountingSupport.toPortfolioResponse(
            PortfolioAccountingSupport.initializePortfolio(p),
            portfolioTransactionRepository.existsByPortfolio_Id(p.getId())
        ));
    }

    @Transactional
    @PreAuthorize("hasAnyAuthority('PAPER_TRADE_EXECUTE','CREDENTIAL_MANAGE','USER_MANAGE')")
    public PortfolioResponse updateMetadata(
        UUID portfolioUuid,
        UpdatePortfolioMetadataRequest request,
        Long actorUserId,
        Collection<? extends GrantedAuthority> authorities,
        String sourceIp,
        String correlationId
    ) {
        PortfolioEntity portfolio = portfolioRepository.findByExternalUuidForUpdate(portfolioUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Portfolio was not found."));
        PortfolioAccountingSupport.enforceOwner(
            portfolio, actorUserId, "Only the portfolio owner may update portfolio metadata."
        );
        requireScopeWritePermission(portfolio.getAccountScope(), extractAuthorities(authorities));

        String newName = request.portfolioName().trim();
        String oldName = portfolio.getPortfolioName();
        if (!newName.equals(oldName)
            && portfolioRepository.existsByUser_IdAndAccountScopeAndPortfolioName(
                portfolio.getUser().getId(), portfolio.getAccountScope(), newName)) {
            throw new DuplicateResourceException(
                "DUPLICATE_PORTFOLIO",
                "Portfolio '" + newName + "' already exists in " + portfolio.getAccountScope() + " scope."
            );
        }

        portfolio.setPortfolioName(newName);
        PortfolioEntity saved = portfolioRepository.saveAndFlush(portfolio);

        securityAuditService.recordSecurityAndAudit(
            saved.getUser(),
            AuditActorType.USER,
            null,
            "PORTFOLIO_METADATA_UPDATED",
            SecurityEventSeverity.INFO,
            SecurityEventOutcome.SUCCESS,
            "Portfolio",
            saved.getExternalUuid().toString(),
            "Updated portfolio name to '" + newName + "' (" + saved.getAccountScope() + ")",
            Map.of("portfolioName", oldName, "accountScope", saved.getAccountScope().name()),
            Map.of("portfolioName", newName, "accountScope", saved.getAccountScope().name()),
            sourceIp,
            PortfolioAccountingSupport.resolveCorrelationId(correlationId)
        );
        boolean hasFinancialRecords = portfolioTransactionRepository.existsByPortfolio_Id(saved.getId());
        return PortfolioAccountingSupport.toPortfolioResponse(
            PortfolioAccountingSupport.initializePortfolio(saved),
            hasFinancialRecords
        );
    }

    @Transactional
    @PreAuthorize("hasAnyAuthority('PAPER_TRADE_EXECUTE','CREDENTIAL_MANAGE','USER_MANAGE')")
    public PortfolioResponse setAccountActive(
        UUID portfolioUuid,
        boolean active,
        String reason,
        Long actorUserId,
        Collection<? extends GrantedAuthority> authorities,
        String sourceIp,
        String correlationId
    ) {
        PortfolioEntity portfolio = portfolioRepository.findByExternalUuidForUpdate(portfolioUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Portfolio was not found."));
        Set<String> perms = extractAuthorities(authorities);
        if (!perms.contains(RbacConstants.PERM_USER_MANAGE)) {
            PortfolioAccountingSupport.enforceOwner(
                portfolio, actorUserId, "Only the portfolio owner or an administrator may change portfolio status."
            );
            requireScopeWritePermission(portfolio.getAccountScope(), perms);
        }

        boolean wasActive = Boolean.TRUE.equals(portfolio.getIsActive());
        if (wasActive == active) {
            throw new BusinessRuleViolationException(
                "PORTFOLIO_STATUS_UNCHANGED",
                "Portfolio is already " + (active ? "active" : "disabled") + "."
            );
        }

        portfolio.setIsActive(active);
        PortfolioEntity saved = portfolioRepository.saveAndFlush(portfolio);

        securityAuditService.recordSecurityAndAudit(
            saved.getUser(),
            AuditActorType.USER,
            null,
            active ? "PORTFOLIO_ACTIVATED" : "PORTFOLIO_DISABLED",
            SecurityEventSeverity.WARNING,
            SecurityEventOutcome.SUCCESS,
            "Portfolio",
            saved.getExternalUuid().toString(),
            (active ? "Activated " : "Disabled ") + saved.getAccountScope() + " portfolio: " + reason.trim(),
            Map.of("isActive", wasActive, "accountScope", saved.getAccountScope().name()),
            Map.of("isActive", active, "accountScope", saved.getAccountScope().name(), "reason", reason.trim()),
            sourceIp,
            PortfolioAccountingSupport.resolveCorrelationId(correlationId)
        );
        boolean hasFinancialRecords = portfolioTransactionRepository.existsByPortfolio_Id(saved.getId());
        return PortfolioAccountingSupport.toPortfolioResponse(
            PortfolioAccountingSupport.initializePortfolio(saved),
            hasFinancialRecords
        );
    }

    @Transactional
    @PreAuthorize("hasAnyAuthority('PAPER_TRADE_EXECUTE','USER_MANAGE')")
    public void deletePortfolio(UUID portfolioUuid, Long actorUserId) {
        PortfolioEntity portfolio = portfolioRepository.findByExternalUuidForUpdate(portfolioUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Portfolio was not found."));
        PortfolioAccountingSupport.enforceOwner(
            portfolio, actorUserId, "Only the portfolio owner may delete an empty portfolio."
        );
        if (portfolioTransactionRepository.existsByPortfolio_Id(portfolio.getId())) {
            throw new BusinessRuleViolationException(
                "IMMUTABLE_FINANCIAL_HISTORY",
                "Cannot delete a portfolio containing immutable financial ledger transactions."
            );
        }
        throw new BusinessRuleViolationException(
            "PORTFOLIO_DESTRUCTIVE_DELETE_FORBIDDEN",
            "Destructive deletion of portfolio accounts is forbidden; disable the portfolio instead."
        );
    }

    private ExchangeAccountEntity resolveAndValidateExchangeAccount(
        AccountScope scope,
        String rawExchUuid,
        Long ownerUserId
    ) {
        if (scope == AccountScope.PAPER) {
            if (rawExchUuid != null && !rawExchUuid.isBlank()) {
                throw new BusinessRuleViolationException(
                    "CROSS_SCOPE_EXCHANGE_ACCOUNT_FORBIDDEN",
                    "PAPER portfolios must not attach an exchange_account_id."
                );
            }
            return null;
        }
        if (rawExchUuid == null || rawExchUuid.isBlank()) {
            throw new BusinessRuleViolationException(
                "EXCHANGE_ACCOUNT_REQUIRED_FOR_LIVE",
                "LIVE portfolios require a valid owned exchangeAccountUuid."
            );
        }
        UUID exchUuid = MappingSupport.parseUuid(rawExchUuid, "exchangeAccountUuid");
        ExchangeAccountEntity account = exchangeAccountRepository.findByExternalUuid(exchUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Exchange account was not found."));
        if (!account.getUser().getId().equals(ownerUserId)) {
            throw new UnauthorizedOperationException(
                "EXCHANGE_ACCOUNT_OWNERSHIP_REQUIRED",
                "Cannot attach another user's exchange account to your portfolio."
            );
        }
        return account;
    }

    private static void requireScopeWritePermission(AccountScope scope, Set<String> perms) {
        if (scope == AccountScope.PAPER) {
            if (!perms.contains(RbacConstants.PERM_PAPER_TRADE_EXECUTE)
                && !perms.contains(RbacConstants.PERM_USER_MANAGE)) {
                throw new AccessDeniedException("PAPER portfolio modification requires PAPER_TRADE_EXECUTE permission.");
            }
            return;
        }
        if (!perms.contains(RbacConstants.PERM_CREDENTIAL_MANAGE)
            && !perms.contains(RbacConstants.PERM_USER_MANAGE)) {
            throw new AccessDeniedException("LIVE portfolio modification requires CREDENTIAL_MANAGE or USER_MANAGE permission.");
        }
    }

    private static Set<String> extractAuthorities(Collection<? extends GrantedAuthority> authorities) {
        return authorities == null
            ? Set.of()
            : authorities.stream().map(GrantedAuthority::getAuthority).collect(Collectors.toSet());
    }

    private static Pageable clampPageable(Pageable pageable) {
        if (pageable == null || pageable.isUnpaged()) {
            return PageRequest.of(0, 20);
        }
        int safePage = Math.max(0, pageable.getPageNumber());
        int safeSize = Math.max(1, Math.min(pageable.getPageSize(), MAX_PAGE_SIZE));
        return PageRequest.of(safePage, safeSize);
    }
}
