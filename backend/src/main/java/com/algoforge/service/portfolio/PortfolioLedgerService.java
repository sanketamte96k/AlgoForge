package com.algoforge.service.portfolio;

import com.algoforge.common.api.PagedData;
import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.exception.DuplicateResourceException;
import com.algoforge.common.exception.ResourceNotFoundException;
import com.algoforge.common.exception.UnauthorizedOperationException;
import com.algoforge.common.mapping.MappingSupport;
import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.entity.PaperOperationEvidenceEntity;
import com.algoforge.entity.PortfolioBalanceEntity;
import com.algoforge.entity.PortfolioEntity;
import com.algoforge.entity.PortfolioTransactionEntity;
import com.algoforge.entity.UserEntity;
import com.algoforge.enums.AccountScope;
import com.algoforge.enums.AuditActorType;
import com.algoforge.enums.PortfolioTransactionEntryType;
import com.algoforge.enums.ReversiblePortfolioEntryType;
import com.algoforge.enums.SecurityEventOutcome;
import com.algoforge.enums.SecurityEventSeverity;
import com.algoforge.repository.PaperOperationEvidenceRepository;
import com.algoforge.repository.PortfolioBalanceRepository;
import com.algoforge.repository.PortfolioRepository;
import com.algoforge.repository.PortfolioTransactionRepository;
import com.algoforge.repository.UserRepository;
import com.algoforge.service.audit.SecurityAuditService;
import com.algoforge.service.identity.RbacConstants;
import com.algoforge.service.portfolio.PortfolioAccountingSupport.LedgerTotals;
import com.algoforge.service.portfolio.dto.PortfolioDtos.PortfolioBalanceSummaryResponse;
import com.algoforge.service.portfolio.dto.PortfolioDtos.PortfolioTransactionResponse;
import com.algoforge.service.portfolio.dto.PortfolioDtos.PostPortfolioTransactionRequest;
import com.algoforge.service.portfolio.dto.PortfolioDtos.ReversePortfolioTransactionRequest;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/**
 * Append-only portfolio ledger, balance, F-04 reconciliation-cursor, and Option A reversal
 * service enforcing canonical locking ({@code portfolios -> portfolio_balances -> portfolio_transactions}),
 * exact {@link BigDecimal} arithmetic, strict paper/live isolation, and idempotency.
 */
@Service
public class PortfolioLedgerService {

    public static final String EVIDENCE_PAPER_INITIAL_CAPITAL = "PAPER_INITIAL_CAPITAL";
    public static final String EVIDENCE_PAPER_INITIAL_CAPITAL_CONFLICT = "PAPER_INITIAL_CAPITAL_CONFLICT";
    private static final int MAX_PAGE_SIZE = 100;
    private static final int LEDGER_SCAN_BATCH = 200;
    private static final Set<String> ALLOWED_INITIAL_CAPITAL_REF_TYPES = Set.of(
        "MANUAL_ADJUSTMENT",
        "PAPER_TRADING_SESSION",
        "INITIAL_CAPITAL"
    );

    private final PortfolioRepository portfolioRepository;
    private final PortfolioBalanceRepository portfolioBalanceRepository;
    private final PortfolioTransactionRepository portfolioTransactionRepository;
    private final PaperOperationEvidenceRepository paperOperationEvidenceRepository;
    private final UserRepository userRepository;
    private final SecurityAuditService securityAuditService;
    private final ObjectMapper objectMapper;
    private final Clock utcClock;

    public PortfolioLedgerService(
        PortfolioRepository portfolioRepository,
        PortfolioBalanceRepository portfolioBalanceRepository,
        PortfolioTransactionRepository portfolioTransactionRepository,
        PaperOperationEvidenceRepository paperOperationEvidenceRepository,
        UserRepository userRepository,
        SecurityAuditService securityAuditService,
        ObjectMapper objectMapper,
        Clock utcClock
    ) {
        this.portfolioRepository = portfolioRepository;
        this.portfolioBalanceRepository = portfolioBalanceRepository;
        this.portfolioTransactionRepository = portfolioTransactionRepository;
        this.paperOperationEvidenceRepository = paperOperationEvidenceRepository;
        this.userRepository = userRepository;
        this.securityAuditService = securityAuditService;
        this.objectMapper = objectMapper;
        this.utcClock = utcClock;
    }

    @Transactional
    @PreAuthorize("hasAnyAuthority('PAPER_TRADE_EXECUTE','LIVE_EXECUTION_CONTROL')")
    public PortfolioTransactionResponse postTransaction(
        UUID portfolioUuid,
        PostPortfolioTransactionRequest request,
        Long actorUserId,
        Collection<? extends GrantedAuthority> authorities,
        String sourceIp,
        String correlationId
    ) {
        return postTransactionInternal(portfolioUuid, request, actorUserId, authorities, sourceIp, correlationId, false);
    }

    @Transactional
    @PreAuthorize("hasAnyAuthority('PAPER_TRADE_EXECUTE','LIVE_EXECUTION_CONTROL')")
    public PortfolioTransactionResponse postTransactionForLockedPortfolio(
        PortfolioEntity lockedPortfolio,
        PostPortfolioTransactionRequest request,
        Long actorUserId,
        Collection<? extends GrantedAuthority> authorities,
        String sourceIp,
        String correlationId
    ) {
        return postTransactionWithLockedPortfolio(
            Objects.requireNonNull(lockedPortfolio, "lockedPortfolio must not be null."),
            request, actorUserId, authorities, sourceIp, correlationId, false
        );
    }

    /**
     * Strictly PAPER-only settlement posting during controlled emergency close, permitting either
     * the portfolio owner (PAPER_TRADE_EXECUTE) or an authorized risk officer (KILL_SWITCH_TRIGGER).
     * Never allows LIVE scope, withdrawals, deposits, or arbitrary ledger adjustments.
     */
    @Transactional
    @PreAuthorize("hasAnyAuthority('KILL_SWITCH_TRIGGER','PAPER_TRADE_EXECUTE')")
    public PortfolioTransactionResponse postPaperEmergencySettlementTransaction(
        UUID portfolioUuid,
        PostPortfolioTransactionRequest request,
        Long actorUserId,
        Collection<? extends GrantedAuthority> authorities,
        String sourceIp,
        String correlationId
    ) {
        validateEmergencySettlementType(request.entryType());
        return postTransactionInternal(portfolioUuid, request, actorUserId, authorities, sourceIp, correlationId, true);
    }

    /**
     * Emergency settlement variant when the caller already holds {@code PRIMARY(id)} lock on {@code lockedPortfolio},
     * avoiding a secondary-index {@code external_uuid FOR UPDATE} re-lock within the same transaction.
     */
    @Transactional
    @PreAuthorize("hasAnyAuthority('KILL_SWITCH_TRIGGER','PAPER_TRADE_EXECUTE')")
    public PortfolioTransactionResponse postPaperEmergencySettlementTransactionForLockedPortfolio(
        PortfolioEntity lockedPortfolio,
        PostPortfolioTransactionRequest request,
        Long actorUserId,
        Collection<? extends GrantedAuthority> authorities,
        String sourceIp,
        String correlationId
    ) {
        validateEmergencySettlementType(request.entryType());
        return postTransactionWithLockedPortfolio(
            Objects.requireNonNull(lockedPortfolio, "lockedPortfolio must not be null."),
            request, actorUserId, authorities, sourceIp, correlationId, true
        );
    }

    private static void validateEmergencySettlementType(PortfolioTransactionEntryType entryType) {
        if (entryType != PortfolioTransactionEntryType.MARGIN_RELEASE
            && entryType != PortfolioTransactionEntryType.REALIZED_GROSS_PNL
            && entryType != PortfolioTransactionEntryType.FEE
            && entryType != PortfolioTransactionEntryType.FUNDING) {
            throw new BusinessRuleViolationException(
                "EMERGENCY_SETTLEMENT_TYPE_FORBIDDEN",
                "Controlled emergency settlement only permits MARGIN_RELEASE, REALIZED_GROSS_PNL, FEE, or FUNDING."
            );
        }
    }

    private PortfolioTransactionResponse postTransactionInternal(
        UUID portfolioUuid,
        PostPortfolioTransactionRequest request,
        Long actorUserId,
        Collection<? extends GrantedAuthority> authorities,
        String sourceIp,
        String correlationId,
        boolean emergencyPaperSettlement
    ) {
        if (request.entryType() == PortfolioTransactionEntryType.CORRECTION_REVERSAL) {
            throw new BusinessRuleViolationException(
                "USE_REVERSAL_ENDPOINT",
                "CORRECTION_REVERSAL entries must be posted exclusively via the dedicated reversal operation."
            );
        }

        // Canonical lock order: portfolios -> portfolio_balances
        PortfolioEntity portfolio = portfolioRepository.findByExternalUuidForUpdate(portfolioUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Portfolio was not found."));
        return postTransactionWithLockedPortfolio(
            portfolio, request, actorUserId, authorities, sourceIp, correlationId, emergencyPaperSettlement
        );
    }

    private PortfolioTransactionResponse postTransactionWithLockedPortfolio(
        PortfolioEntity portfolio,
        PostPortfolioTransactionRequest request,
        Long actorUserId,
        Collection<? extends GrantedAuthority> authorities,
        String sourceIp,
        String correlationId,
        boolean emergencyPaperSettlement
    ) {
        if (request.entryType() == PortfolioTransactionEntryType.CORRECTION_REVERSAL) {
            throw new BusinessRuleViolationException(
                "USE_REVERSAL_ENDPOINT",
                "CORRECTION_REVERSAL entries must be posted exclusively via the dedicated reversal operation."
            );
        }
        PortfolioAccountingSupport.enforceScope(portfolio, request.expectedScope());

        Set<String> perms = authorities == null
            ? Set.of()
            : authorities.stream().map(GrantedAuthority::getAuthority).collect(Collectors.toSet());
        if (emergencyPaperSettlement) {
            if (portfolio.getAccountScope() != AccountScope.PAPER) {
                throw new BusinessRuleViolationException(
                    "PAPER_SCOPE_REQUIRED",
                    "Controlled paper emergency settlement cannot target LIVE portfolios."
                );
            }
            boolean isOwnerExec = actorUserId != null
                && portfolio.getUser().getId().equals(actorUserId)
                && perms.contains(RbacConstants.PERM_PAPER_TRADE_EXECUTE);
            boolean isKillSwitchOfficer = perms.contains(RbacConstants.PERM_KILL_SWITCH_TRIGGER);
            if (!isOwnerExec && !isKillSwitchOfficer) {
                throw new AccessDeniedException(
                    "Controlled PAPER emergency settlement requires portfolio ownership (PAPER_TRADE_EXECUTE) or KILL_SWITCH_TRIGGER."
                );
            }
        } else {
            PortfolioAccountingSupport.enforceOwner(
                portfolio, actorUserId, "Only the portfolio owner may post ledger entries."
            );
            if (portfolio.getAccountScope() == AccountScope.PAPER) {
                if (!perms.contains(RbacConstants.PERM_PAPER_TRADE_EXECUTE)) {
                    throw new AccessDeniedException("PAPER ledger postings require PAPER_TRADE_EXECUTE.");
                }
            } else if (!perms.contains(RbacConstants.PERM_LIVE_EXECUTION_CONTROL)) {
                throw new AccessDeniedException("LIVE ledger postings require LIVE_EXECUTION_CONTROL.");
            }
        }

        if (!Boolean.TRUE.equals(portfolio.getIsActive())) {
            throw new BusinessRuleViolationException(
                "PORTFOLIO_INACTIVE",
                "Cannot post ledger transactions to a disabled portfolio."
            );
        }

        String currency = PortfolioAccountingSupport.normalizeCurrency(request.settlementCurrency());
        BigDecimal signedAmount = PortfolioAccountingSupport.scaleMoney(
            request.signedAmountSettlement(), "signedAmountSettlement"
        );
        BigDecimal marginDelta = request.marginDeltaSettlement() == null
            ? PortfolioAccountingSupport.ZERO_8
            : PortfolioAccountingSupport.scaleMoney(request.marginDeltaSettlement(), "marginDeltaSettlement");

        validateEntryTypeDimensions(request.entryType(), signedAmount, marginDelta);
        PortfolioAccountingSupport.validateReferenceIntegrity(
            portfolio.getAccountScope(), request.referenceEntityType(), request.referenceEntityId()
        );

        PortfolioBalanceEntity balance = loadOrInitLockedBalance(portfolio, currency);

        String idempKey = request.idempotencyKey().trim();
        var existingOpt = portfolioTransactionRepository.findByIdempotencyKey(idempKey);
        if (existingOpt.isPresent()) {
            PortfolioTransactionEntity existing = existingOpt.get();
            if (existing.getPortfolio().getId().equals(portfolio.getId())
                && existing.getSettlementCurrency().equals(currency)
                && existing.getEntryType() == request.entryType()
                && existing.getSignedAmountSettlement().compareTo(signedAmount) == 0
                && existing.getMarginDeltaSettlement().compareTo(marginDelta) == 0) {
                return PortfolioAccountingSupport.toTransactionResponse(
                    PortfolioAccountingSupport.initializeTransaction(existing)
                );
            }
            throw new DuplicateResourceException(
                "DUPLICATE_IDEMPOTENCY_KEY",
                "Idempotency key '" + idempKey + "' already exists with conflicting payload."
            );
        }

        BigDecimal priorCash = balance.getCashBalance();
        boolean trackPaperInrDeposit = portfolio.getAccountScope() == AccountScope.PAPER
            && "INR".equalsIgnoreCase(portfolio.getReportingCurrency())
            && "INR".equalsIgnoreCase(currency)
            && request.entryType() == PortfolioTransactionEntryType.DEPOSIT;
        LedgerHistorySummary priorHistory = trackPaperInrDeposit
            ? summarizePortfolioLedgerHistory(portfolio.getId())
            : null;
        boolean hasExistingInitMarker = trackPaperInrDeposit && !paperOperationEvidenceRepository
            .findByPortfolio_IdAndEvidenceCategoryAndIdGreaterThanOrderByIdAsc(
                portfolio.getId(), EVIDENCE_PAPER_INITIAL_CAPITAL, 0L, PageRequest.of(0, 1)
            ).getContent().isEmpty();

        boolean countsPnl = PortfolioAccountingSupport.countsTowardTradingPnl(request.entryType(), null);
        BigDecimal newCash = balance.getCashBalance().add(signedAmount);
        BigDecimal newLocked = balance.getLockedMargin().add(marginDelta);
        BigDecimal newAvailable = newCash.subtract(newLocked);
        validateResultingBalanceNonNegative(newLocked, newAvailable);

        BigDecimal newRealized = countsPnl
            ? balance.getRealizedNetPnlCumulative().add(signedAmount)
            : balance.getRealizedNetPnlCumulative();
        BigDecimal newEquity = newCash.add(balance.getUnrealizedGrossPnlCurrent());

        String safeCorr = PortfolioAccountingSupport.resolveCorrelationId(correlationId);
        Instant serverRecordedAtUtc = utcClock.instant();
        Instant occurredAt = request.occurredAtUtc() == null
            ? serverRecordedAtUtc
            : MappingSupport.preserveUtc(request.occurredAtUtc());

        BigDecimal fxRate = request.fxRateToReporting() == null
            ? null
            : MappingSupport.requireScaleAtMost(request.fxRateToReporting(), 10, "fxRateToReporting");
        BigDecimal reportingEquiv = fxRate == null
            ? null
            : signedAmount.multiply(fxRate).setScale(8, RoundingMode.HALF_UP);

        PortfolioTransactionEntity tx = new PortfolioTransactionEntity();
        tx.setExternalUuid(UuidV7Generator.generate());
        tx.setPortfolio(portfolio);
        tx.setIdempotencyKey(idempKey);
        tx.setCorrelationId(safeCorr);
        tx.setEntryType(request.entryType());
        tx.setCountsTowardTradingPnl(countsPnl);
        tx.setSettlementCurrency(currency);
        tx.setSignedAmountSettlement(signedAmount);
        tx.setMarginDeltaSettlement(marginDelta);
        tx.setCashBalanceAfter(newCash.setScale(8, RoundingMode.UNNECESSARY));
        tx.setLockedMarginAfter(newLocked.setScale(8, RoundingMode.UNNECESSARY));
        tx.setAvailableBalanceAfter(newAvailable.setScale(8, RoundingMode.UNNECESSARY));
        tx.setReportingCurrency(fxRate == null ? null : portfolio.getReportingCurrency());
        tx.setFxRateToReporting(fxRate);
        tx.setAmountReportingEquiv(reportingEquiv);
        tx.setReferenceEntityType(request.referenceEntityType() == null || request.referenceEntityType().isBlank()
            ? null
            : request.referenceEntityType().trim().toUpperCase());
        tx.setReferenceEntityId(request.referenceEntityId());
        tx.setOccurredAtUtc(occurredAt);
        PortfolioTransactionEntity savedTx = portfolioTransactionRepository.saveAndFlush(tx);

        if (trackPaperInrDeposit) {
            recordAuthoritativeInitialCapitalMarkerIfApplicable(
                portfolio, savedTx, priorCash, priorHistory, hasExistingInitMarker, serverRecordedAtUtc, safeCorr
            );
        }

        // F-04 Atomic cursor + balance maintenance in same transaction
        balance.setCashBalance(newCash.setScale(8, RoundingMode.UNNECESSARY));
        balance.setLockedMargin(newLocked.setScale(8, RoundingMode.UNNECESSARY));
        balance.setAvailableBalance(newAvailable.setScale(8, RoundingMode.UNNECESSARY));
        balance.setRealizedNetPnlCumulative(newRealized.setScale(8, RoundingMode.UNNECESSARY));
        balance.setTotalEquityCurrency(newEquity.setScale(8, RoundingMode.UNNECESSARY));
        balance.setLastReconciledTxId(savedTx.getId());
        portfolioBalanceRepository.saveAndFlush(balance);

        Map<String, Object> auditAfter = new LinkedHashMap<>();
        auditAfter.put("txUuid", savedTx.getExternalUuid().toString());
        auditAfter.put("entryType", savedTx.getEntryType().name());
        auditAfter.put("currency", currency);
        auditAfter.put("signedAmount", signedAmount.toPlainString());
        auditAfter.put("marginDelta", marginDelta.toPlainString());
        auditAfter.put("accountScope", portfolio.getAccountScope().name());
        if (savedTx.getReferenceEntityType() != null) {
            auditAfter.put("referenceEntityType", savedTx.getReferenceEntityType());
            auditAfter.put("referenceEntityId", savedTx.getReferenceEntityId());
        }

        securityAuditService.recordSecurityAndAudit(
            portfolio.getUser(),
            AuditActorType.USER,
            null,
            "PORTFOLIO_LEDGER_TX_POSTED",
            SecurityEventSeverity.INFO,
            SecurityEventOutcome.SUCCESS,
            "PortfolioTransaction",
            savedTx.getExternalUuid().toString(),
            "Posted " + savedTx.getEntryType() + " on " + portfolio.getAccountScope() + " portfolio",
            null,
            auditAfter,
            sourceIp,
            safeCorr
        );
        return PortfolioAccountingSupport.toTransactionResponse(
            PortfolioAccountingSupport.initializeTransaction(savedTx)
        );
    }

    @Transactional
    @PreAuthorize("hasAuthority('LEDGER_REVERSAL')")
    public PortfolioTransactionResponse reverseTransaction(
        UUID originalTxUuid,
        ReversePortfolioTransactionRequest request,
        Long actorUserId,
        String sourceIp,
        String correlationId
    ) {
        UserEntity actor = userRepository.findById(actorUserId)
            .orElseThrow(() -> new UnauthorizedOperationException("Acting user account was not found."));

        // Canonical lock order: portfolio -> balance -> transaction
        PortfolioTransactionEntity origLookup = portfolioTransactionRepository.findByExternalUuid(originalTxUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Original portfolio transaction was not found."));
        PortfolioEntity portfolio = portfolioRepository.findByIdForUpdate(origLookup.getPortfolio().getId())
            .orElseThrow(() -> new ResourceNotFoundException("Portfolio was not found."));
        PortfolioBalanceEntity balance = loadOrInitLockedBalance(portfolio, origLookup.getSettlementCurrency());
        PortfolioTransactionEntity orig = portfolioTransactionRepository.findByIdForUpdate(origLookup.getId())
            .orElseThrow(() -> new ResourceNotFoundException("Original portfolio transaction was not found."));

        if (orig.getEntryType() == PortfolioTransactionEntryType.CORRECTION_REVERSAL) {
            throw new BusinessRuleViolationException(
                "CHAINED_REVERSAL_FORBIDDEN",
                "Cannot reverse a CORRECTION_REVERSAL entry."
            );
        }
        if (portfolioTransactionRepository.existsByReversalOfTx_Id(orig.getId())) {
            throw new DuplicateResourceException(
                "DUPLICATE_REVERSAL",
                "Transaction " + originalTxUuid + " has already been reversed."
            );
        }

        String idempKey = request.idempotencyKey().trim();
        if (portfolioTransactionRepository.findByIdempotencyKey(idempKey).isPresent()) {
            throw new DuplicateResourceException(
                "DUPLICATE_IDEMPOTENCY_KEY",
                "Idempotency key '" + idempKey + "' already exists."
            );
        }

        BigDecimal revCash = orig.getSignedAmountSettlement().negate().setScale(8, RoundingMode.UNNECESSARY);
        BigDecimal revMargin = orig.getMarginDeltaSettlement().negate().setScale(8, RoundingMode.UNNECESSARY);
        ReversiblePortfolioEntryType reversedEntryType = ReversiblePortfolioEntryType.valueOf(orig.getEntryType().name());
        boolean countsPnl = PortfolioAccountingSupport.countsTowardTradingPnl(
            PortfolioTransactionEntryType.CORRECTION_REVERSAL, reversedEntryType
        );

        BigDecimal newCash = balance.getCashBalance().add(revCash);
        BigDecimal newLocked = balance.getLockedMargin().add(revMargin);
        BigDecimal newAvailable = newCash.subtract(newLocked);
        validateResultingBalanceNonNegative(newLocked, newAvailable);

        BigDecimal newRealized = countsPnl
            ? balance.getRealizedNetPnlCumulative().add(revCash)
            : balance.getRealizedNetPnlCumulative();
        BigDecimal newEquity = newCash.add(balance.getUnrealizedGrossPnlCurrent());

        String safeCorr = PortfolioAccountingSupport.resolveCorrelationId(correlationId);
        Instant now = utcClock.instant();

        // Notice ID is NEVER supplied manually (AUTO_INCREMENT + Option A reversal pairing).
        PortfolioTransactionEntity reversal = new PortfolioTransactionEntity();
        reversal.setExternalUuid(UuidV7Generator.generate());
        reversal.setPortfolio(portfolio);
        reversal.setReversalOfTx(orig);
        reversal.setIdempotencyKey(idempKey);
        reversal.setCorrelationId(safeCorr);
        reversal.setEntryType(PortfolioTransactionEntryType.CORRECTION_REVERSAL);
        reversal.setReversedEntryType(reversedEntryType);
        reversal.setCountsTowardTradingPnl(countsPnl);
        reversal.setSettlementCurrency(orig.getSettlementCurrency());
        reversal.setSignedAmountSettlement(revCash);
        reversal.setMarginDeltaSettlement(revMargin);
        reversal.setCashBalanceAfter(newCash.setScale(8, RoundingMode.UNNECESSARY));
        reversal.setLockedMarginAfter(newLocked.setScale(8, RoundingMode.UNNECESSARY));
        reversal.setAvailableBalanceAfter(newAvailable.setScale(8, RoundingMode.UNNECESSARY));
        reversal.setReportingCurrency(orig.getReportingCurrency());
        reversal.setFxRateToReporting(orig.getFxRateToReporting());
        reversal.setAmountReportingEquiv(
            orig.getAmountReportingEquiv() == null ? null : orig.getAmountReportingEquiv().negate()
        );
        reversal.setReferenceEntityType("PORTFOLIO_TRANSACTION");
        reversal.setReferenceEntityId(orig.getId());
        reversal.setOccurredAtUtc(now);
        PortfolioTransactionEntity savedRev = portfolioTransactionRepository.saveAndFlush(reversal);

        // F-04 Atomic reconciliation cursor + cached balance update
        balance.setCashBalance(newCash.setScale(8, RoundingMode.UNNECESSARY));
        balance.setLockedMargin(newLocked.setScale(8, RoundingMode.UNNECESSARY));
        balance.setAvailableBalance(newAvailable.setScale(8, RoundingMode.UNNECESSARY));
        balance.setRealizedNetPnlCumulative(newRealized.setScale(8, RoundingMode.UNNECESSARY));
        balance.setTotalEquityCurrency(newEquity.setScale(8, RoundingMode.UNNECESSARY));
        balance.setLastReconciledTxId(savedRev.getId());
        portfolioBalanceRepository.saveAndFlush(balance);

        securityAuditService.recordSecurityAndAudit(
            actor,
            AuditActorType.USER,
            null,
            "PORTFOLIO_TRANSACTION_REVERSED",
            SecurityEventSeverity.WARNING,
            SecurityEventOutcome.SUCCESS,
            "PortfolioTransaction",
            savedRev.getExternalUuid().toString(),
            "Reversed portfolio transaction " + originalTxUuid + ": " + request.reason().trim(),
            Map.of("originalTxUuid", orig.getExternalUuid().toString(), "originalType", orig.getEntryType().name()),
            Map.of("reversalTxUuid", savedRev.getExternalUuid().toString(), "revCash", revCash.toPlainString()),
            sourceIp,
            safeCorr
        );
        return PortfolioAccountingSupport.toTransactionResponse(
            PortfolioAccountingSupport.initializeTransaction(savedRev)
        );
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('PORTFOLIO_READ')")
    public PortfolioBalanceSummaryResponse getBalanceSummary(
        UUID portfolioUuid,
        String rawCurrency,
        Long actorUserId,
        boolean canAuditRead
    ) {
        PortfolioEntity portfolio = portfolioRepository.findByExternalUuid(portfolioUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Portfolio was not found."));
        PortfolioAccountingSupport.enforceReadable(
            portfolio, actorUserId, canAuditRead, "You do not have permission to view this portfolio's balance."
        );
        String currency = (rawCurrency == null || rawCurrency.isBlank())
            ? portfolio.getReportingCurrency()
            : PortfolioAccountingSupport.normalizeCurrency(rawCurrency);

        PortfolioBalanceEntity cached = portfolioBalanceRepository
            .findByPortfolio_IdAndCurrency(portfolio.getId(), currency)
            .orElseThrow(() -> new ResourceNotFoundException("Portfolio balance not initialized for " + currency + "."));

        LedgerTotals derived = PortfolioAccountingSupport.deriveLedgerTotals(
            portfolioTransactionRepository, portfolio.getId(), currency
        );

        BigDecimal unrealized = cached.getUnrealizedGrossPnlCurrent();
        BigDecimal equity = derived.cashBalance().add(unrealized).setScale(8, RoundingMode.UNNECESSARY);
        BigDecimal marginUtilPct = cached.getCashBalance().compareTo(BigDecimal.ZERO) > 0
            ? cached.getLockedMargin().multiply(PortfolioAccountingSupport.ONE_HUNDRED_4)
                .divide(cached.getCashBalance(), 4, RoundingMode.HALF_UP)
            : BigDecimal.ZERO.setScale(4, RoundingMode.UNNECESSARY);

        boolean cursorMatches = (cached.getLastReconciledTxId() == null && derived.latestTxId() == null)
            || (cached.getLastReconciledTxId() != null && cached.getLastReconciledTxId().equals(derived.latestTxId()));
        boolean reconciled = cursorMatches
            && cached.getCashBalance().compareTo(derived.cashBalance()) == 0
            && cached.getLockedMargin().compareTo(derived.lockedMargin()) == 0
            && cached.getAvailableBalance().compareTo(derived.availableBalance()) == 0
            && cached.getRealizedNetPnlCumulative().compareTo(derived.realizedNetPnl()) == 0;

        String lastReconciledUuid = null;
        if (cached.getLastReconciledTxId() != null) {
            lastReconciledUuid = portfolioTransactionRepository.findById(cached.getLastReconciledTxId())
                .map(tx -> tx.getExternalUuid().toString())
                .orElse(null);
        }

        String marginAccuracyNote = portfolio.getAccountScope() == AccountScope.PAPER
            ? "SIMULATED_PAPER_MARGIN"
            : "ESTIMATED_LOCAL_NOT_EXCHANGE_VERIFIED";

        return new PortfolioBalanceSummaryResponse(
            portfolio.getExternalUuid().toString(),
            portfolio.getAccountScope(),
            currency,
            cached.getCashBalance(),
            cached.getLockedMargin(),
            cached.getAvailableBalance(),
            marginUtilPct,
            cached.getRealizedNetPnlCumulative(),
            unrealized,
            equity,
            derived.cashBalance(),
            derived.lockedMargin(),
            derived.availableBalance(),
            derived.realizedNetPnl(),
            lastReconciledUuid,
            reconciled,
            marginAccuracyNote,
            MappingSupport.preserveUtc(cached.getUpdatedAtUtc())
        );
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('PORTFOLIO_READ')")
    public PagedData<PortfolioTransactionResponse> listTransactions(
        UUID portfolioUuid,
        String rawCurrency,
        Long actorUserId,
        boolean canAuditRead,
        Pageable pageable
    ) {
        PortfolioEntity portfolio = portfolioRepository.findByExternalUuid(portfolioUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Portfolio was not found."));
        PortfolioAccountingSupport.enforceReadable(
            portfolio, actorUserId, canAuditRead, "You do not have permission to view this portfolio's ledger."
        );
        String currency = (rawCurrency == null || rawCurrency.isBlank())
            ? portfolio.getReportingCurrency()
            : PortfolioAccountingSupport.normalizeCurrency(rawCurrency);

        Pageable bounded = PageRequest.of(
            Math.max(0, pageable.getPageNumber()),
            Math.max(1, Math.min(pageable.getPageSize(), MAX_PAGE_SIZE))
        );
        Page<PortfolioTransactionEntity> page = portfolioTransactionRepository
            .findByPortfolio_IdAndSettlementCurrencyOrderByOccurredAtUtcDescIdDesc(
                portfolio.getId(), currency, bounded
            );
        return PagedData.fromPage(
            page,
            tx -> PortfolioAccountingSupport.toTransactionResponse(PortfolioAccountingSupport.initializeTransaction(tx))
        );
    }

    private PortfolioBalanceEntity loadOrInitLockedBalance(PortfolioEntity portfolio, String currency) {
        return portfolioBalanceRepository.findByPortfolioIdAndCurrencyForUpdate(portfolio.getId(), currency)
            .orElseGet(() -> {
                PortfolioBalanceEntity bal = new PortfolioBalanceEntity();
                bal.setPortfolio(portfolio);
                bal.setCurrency(currency);
                bal.setCashBalance(PortfolioAccountingSupport.ZERO_8);
                bal.setLockedMargin(PortfolioAccountingSupport.ZERO_8);
                bal.setAvailableBalance(PortfolioAccountingSupport.ZERO_8);
                bal.setRealizedNetPnlCumulative(PortfolioAccountingSupport.ZERO_8);
                bal.setUnrealizedGrossPnlCurrent(PortfolioAccountingSupport.ZERO_8);
                bal.setTotalEquityCurrency(PortfolioAccountingSupport.ZERO_8);
                return portfolioBalanceRepository.saveAndFlush(bal);
            });
    }

    private static void validateEntryTypeDimensions(
        PortfolioTransactionEntryType type,
        BigDecimal signedAmount,
        BigDecimal marginDelta
    ) {
        switch (type) {
            case DEPOSIT -> {
                if (signedAmount.compareTo(BigDecimal.ZERO) <= 0 || marginDelta.compareTo(BigDecimal.ZERO) != 0) {
                    throw new BusinessRuleViolationException("INVALID_LEDGER_ENTRY_SEMANTICS",
                        "DEPOSIT requires signedAmountSettlement > 0 and marginDeltaSettlement = 0.");
                }
            }
            case WITHDRAWAL -> {
                if (signedAmount.compareTo(BigDecimal.ZERO) >= 0 || marginDelta.compareTo(BigDecimal.ZERO) != 0) {
                    throw new BusinessRuleViolationException("INVALID_LEDGER_ENTRY_SEMANTICS",
                        "WITHDRAWAL requires signedAmountSettlement < 0 and marginDeltaSettlement = 0.");
                }
            }
            case MARGIN_LOCK -> {
                if (signedAmount.compareTo(BigDecimal.ZERO) != 0 || marginDelta.compareTo(BigDecimal.ZERO) <= 0) {
                    throw new BusinessRuleViolationException("INVALID_LEDGER_ENTRY_SEMANTICS",
                        "MARGIN_LOCK requires signedAmountSettlement = 0 and marginDeltaSettlement > 0.");
                }
            }
            case MARGIN_RELEASE -> {
                if (signedAmount.compareTo(BigDecimal.ZERO) != 0 || marginDelta.compareTo(BigDecimal.ZERO) >= 0) {
                    throw new BusinessRuleViolationException("INVALID_LEDGER_ENTRY_SEMANTICS",
                        "MARGIN_RELEASE requires signedAmountSettlement = 0 and marginDeltaSettlement < 0.");
                }
            }
            case REALIZED_GROSS_PNL, FEE, FUNDING -> {
                if (marginDelta.compareTo(BigDecimal.ZERO) != 0) {
                    throw new BusinessRuleViolationException("INVALID_LEDGER_ENTRY_SEMANTICS",
                        type + " requires marginDeltaSettlement = 0.");
                }
            }
            default -> throw new BusinessRuleViolationException("INVALID_LEDGER_ENTRY_SEMANTICS",
                "Unsupported entryType: " + type);
        }
    }

    private static void validateResultingBalanceNonNegative(BigDecimal lockedMargin, BigDecimal availableBalance) {
        if (lockedMargin.compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessRuleViolationException(
                "INVALID_MARGIN_STATE",
                "Operation would cause negative locked margin."
            );
        }
        if (availableBalance.compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessRuleViolationException(
                "INSUFFICIENT_AVAILABLE_BALANCE",
                "Operation would cause negative available balance."
            );
        }
    }

    private void recordAuthoritativeInitialCapitalMarkerIfApplicable(
        PortfolioEntity portfolio,
        PortfolioTransactionEntity savedTx,
        BigDecimal priorCash,
        LedgerHistorySummary priorHistory,
        boolean hasExistingInitMarker,
        Instant serverRecordedAtUtc,
        String correlationId
    ) {
        if (isTransferOrUnrelatedInitialDeposit(savedTx)) {
            return;
        }
        String idemp = savedTx.getIdempotencyKey() == null ? "" : savedTx.getIdempotencyKey().trim();
        boolean isExplicitInitRequest = "INITIAL_CAPITAL".equalsIgnoreCase(savedTx.getReferenceEntityType())
            || idemp.toLowerCase(Locale.ROOT).startsWith("paper-init-");

        if (!hasExistingInitMarker && !priorHistory.hasUnreversedTx() && priorCash.compareTo(BigDecimal.ZERO) == 0) {
            persistCapitalEvidence(
                portfolio,
                EVIDENCE_PAPER_INITIAL_CAPITAL,
                savedTx,
                serverRecordedAtUtc,
                correlationId,
                Map.ofEntries(
                    Map.entry("portfolioUuid", portfolio.getExternalUuid().toString()),
                    Map.entry("txId", savedTx.getId()),
                    Map.entry("txUuid", savedTx.getExternalUuid().toString()),
                    Map.entry("idempotencyKey", idemp),
                    Map.entry("settlementCurrency", savedTx.getSettlementCurrency()),
                    Map.entry("initialAmount", savedTx.getSignedAmountSettlement().toPlainString()),
                    Map.entry("cashBalanceAfter", savedTx.getCashBalanceAfter().toPlainString()),
                    Map.entry("serverRecordedAtUtc", serverRecordedAtUtc.toString()),
                    Map.entry("uuidV7EpochMs", extractUuidV7EpochMs(savedTx.getExternalUuid())),
                    Map.entry("clientOccurredAtUtc", savedTx.getOccurredAtUtc().toString()),
                    Map.entry("serverLedgerSequence", priorHistory.totalTxCount() + 1L)
                )
            );
            return;
        }

        if ((isExplicitInitRequest && (hasExistingInitMarker || priorHistory.hasUnreversedTx()))
            || (hasExistingInitMarker && !priorHistory.hasUnreversedTradingTx())) {
            persistCapitalEvidence(
                portfolio,
                EVIDENCE_PAPER_INITIAL_CAPITAL_CONFLICT,
                savedTx,
                serverRecordedAtUtc,
                correlationId,
                Map.of(
                    "portfolioUuid", portfolio.getExternalUuid().toString(),
                    "txId", savedTx.getId(),
                    "txUuid", savedTx.getExternalUuid().toString(),
                    "idempotencyKey", idemp,
                    "amount", savedTx.getSignedAmountSettlement().toPlainString(),
                    "hasExistingInitMarker", hasExistingInitMarker,
                    "hasUnreversedTradingTx", priorHistory.hasUnreversedTradingTx(),
                    "serverRecordedAtUtc", serverRecordedAtUtc.toString()
                )
            );
        }
    }

    private void persistCapitalEvidence(
        PortfolioEntity portfolio,
        String category,
        PortfolioTransactionEntity savedTx,
        Instant serverRecordedAtUtc,
        String correlationId,
        Map<String, Object> payload
    ) {
        String json;
        try {
            json = objectMapper.writeValueAsString(normalizeJsonValue(payload));
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to serialize canonical capital initialization evidence.", ex);
        }
        String sha256 = sha256Hex(json);

        PaperOperationEvidenceEntity ev = new PaperOperationEvidenceEntity();
        ev.setExternalUuid(UuidV7Generator.generate());
        ev.setCorrelationId(correlationId);
        ev.setPortfolio(portfolio);
        ev.setEvidenceCategory(category);
        ev.setSourceRef(savedTx.getExternalUuid().toString());
        ev.setEventTimeUtc(serverRecordedAtUtc);
        ev.setPayloadJson(json);
        ev.setPayloadSha256(sha256);
        paperOperationEvidenceRepository.saveAndFlush(ev);
    }

    private LedgerHistorySummary summarizePortfolioLedgerHistory(Long portfolioId) {
        long totalTxCount = 0L;
        Set<Long> reversedTxIds = new LinkedHashSet<>();
        boolean hasUnreversedNonReversal = false;
        boolean hasUnreversedTradingTx = false;
        long afterId = 0L;
        java.util.List<PortfolioTransactionEntity> nonReversalTxs = new java.util.ArrayList<>();
        while (true) {
            Slice<PortfolioTransactionEntity> slice = portfolioTransactionRepository
                .findByPortfolio_IdAndIdGreaterThanOrderByIdAsc(portfolioId, afterId, PageRequest.of(0, LEDGER_SCAN_BATCH));
            List<PortfolioTransactionEntity> batch = slice.getContent();
            if (batch.isEmpty()) {
                break;
            }
            for (PortfolioTransactionEntity t : batch) {
                totalTxCount++;
                if (t.getEntryType() == PortfolioTransactionEntryType.CORRECTION_REVERSAL && t.getReversalOfTx() != null) {
                    reversedTxIds.add(t.getReversalOfTx().getId());
                } else {
                    nonReversalTxs.add(t);
                }
                afterId = t.getId();
            }
            if (!slice.hasNext()) {
                break;
            }
        }
        for (PortfolioTransactionEntity t : nonReversalTxs) {
            if (reversedTxIds.contains(t.getId())) {
                continue;
            }
            hasUnreversedNonReversal = true;
            PortfolioTransactionEntryType type = t.getEntryType();
            if (type == PortfolioTransactionEntryType.MARGIN_LOCK
                || type == PortfolioTransactionEntryType.MARGIN_RELEASE
                || type == PortfolioTransactionEntryType.REALIZED_GROSS_PNL
                || type == PortfolioTransactionEntryType.FEE
                || type == PortfolioTransactionEntryType.FUNDING) {
                hasUnreversedTradingTx = true;
            }
        }
        return new LedgerHistorySummary(totalTxCount, hasUnreversedNonReversal, hasUnreversedTradingTx);
    }

    private static boolean isTransferOrUnrelatedInitialDeposit(PortfolioTransactionEntity tx) {
        String refType = tx.getReferenceEntityType();
        if (refType != null && !refType.isBlank()) {
            String upper = refType.trim().toUpperCase(Locale.ROOT);
            if (!ALLOWED_INITIAL_CAPITAL_REF_TYPES.contains(upper)) {
                return true;
            }
        }
        String idemp = tx.getIdempotencyKey();
        if (idemp != null) {
            String lower = idemp.trim().toLowerCase(Locale.ROOT);
            if (lower.startsWith("transfer:")
                || lower.startsWith("internal-transfer:")
                || lower.contains("-transfer-")) {
                return true;
            }
        }
        return false;
    }

    public static Object normalizeJsonValue(Object value) {
        if (value instanceof Map<?, ?> map) {
            java.util.TreeMap<String, Object> sorted = new java.util.TreeMap<>();
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                sorted.put(String.valueOf(entry.getKey()), normalizeJsonValue(entry.getValue()));
            }
            return sorted;
        }
        if (value instanceof java.util.Collection<?> list) {
            java.util.ArrayList<Object> normalized = new java.util.ArrayList<>(list.size());
            for (Object item : list) {
                normalized.add(normalizeJsonValue(item));
            }
            return normalized;
        }
        return value;
    }

    private static long extractUuidV7EpochMs(UUID uuid) {
        return (uuid.getMostSignificantBits() >>> 16) & 0xFFFFFFFFFFFFL;
    }

    private static String sha256Hex(String input) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm unavailable.", ex);
        }
    }

    private record LedgerHistorySummary(
        long totalTxCount,
        boolean hasUnreversedTx,
        boolean hasUnreversedTradingTx
    ) {
    }
}
