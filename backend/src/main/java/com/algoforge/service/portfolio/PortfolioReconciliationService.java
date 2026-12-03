package com.algoforge.service.portfolio;

import com.algoforge.common.exception.ResourceNotFoundException;
import com.algoforge.entity.PortfolioBalanceEntity;
import com.algoforge.entity.PortfolioEntity;
import com.algoforge.enums.AuditActorType;
import com.algoforge.enums.SecurityEventOutcome;
import com.algoforge.enums.SecurityEventSeverity;
import com.algoforge.repository.PortfolioBalanceRepository;
import com.algoforge.repository.PortfolioRepository;
import com.algoforge.repository.PortfolioTransactionRepository;
import com.algoforge.service.audit.SecurityAuditService;
import com.algoforge.service.portfolio.PortfolioAccountingSupport.LedgerTotals;
import com.algoforge.service.portfolio.dto.PortfolioDtos.ReconciliationReportResponse;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Non-mutating financial reconciliation service comparing cached {@code portfolio_balances}
 * snapshots against append-only {@code portfolio_transactions} ground truth and checking the
 * F-04 {@code last_reconciled_tx_id} cursor. Never silently alters cached balances or inserts
 * automatic compensating ledger entries.
 */
@Service
public class PortfolioReconciliationService {

    private final PortfolioRepository portfolioRepository;
    private final PortfolioBalanceRepository portfolioBalanceRepository;
    private final PortfolioTransactionRepository portfolioTransactionRepository;
    private final SecurityAuditService securityAuditService;
    private final Clock utcClock;

    public PortfolioReconciliationService(
        PortfolioRepository portfolioRepository,
        PortfolioBalanceRepository portfolioBalanceRepository,
        PortfolioTransactionRepository portfolioTransactionRepository,
        SecurityAuditService securityAuditService,
        Clock utcClock
    ) {
        this.portfolioRepository = portfolioRepository;
        this.portfolioBalanceRepository = portfolioBalanceRepository;
        this.portfolioTransactionRepository = portfolioTransactionRepository;
        this.securityAuditService = securityAuditService;
        this.utcClock = utcClock;
    }

    @Transactional
    @PreAuthorize("hasAuthority('PORTFOLIO_READ')")
    public ReconciliationReportResponse reconcilePortfolio(
        UUID portfolioUuid,
        String rawCurrency,
        Long actorUserId,
        boolean canAuditRead,
        String sourceIp,
        String correlationId
    ) {
        PortfolioEntity portfolio = portfolioRepository.findByExternalUuid(portfolioUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Portfolio was not found."));
        PortfolioAccountingSupport.enforceReadable(
            portfolio, actorUserId, canAuditRead, "You do not have permission to reconcile this portfolio."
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

        BigDecimal cashDiff = cached.getCashBalance().subtract(derived.cashBalance()).setScale(8, RoundingMode.UNNECESSARY);
        BigDecimal marginDiff = cached.getLockedMargin().subtract(derived.lockedMargin()).setScale(8, RoundingMode.UNNECESSARY);
        BigDecimal availDiff = cached.getAvailableBalance().subtract(derived.availableBalance()).setScale(8, RoundingMode.UNNECESSARY);
        BigDecimal pnlDiff = cached.getRealizedNetPnlCumulative().subtract(derived.realizedNetPnl()).setScale(8, RoundingMode.UNNECESSARY);

        BigDecimal ledgerEquity = derived.cashBalance().add(cached.getUnrealizedGrossPnlCurrent()).setScale(8, RoundingMode.UNNECESSARY);
        BigDecimal equityDiff = cached.getTotalEquityCurrency().subtract(ledgerEquity).setScale(8, RoundingMode.UNNECESSARY);

        boolean cursorSynced = (cached.getLastReconciledTxId() == null && derived.latestTxId() == null)
            || (cached.getLastReconciledTxId() != null && cached.getLastReconciledTxId().equals(derived.latestTxId()));

        List<String> notes = new ArrayList<>();
        if (cashDiff.compareTo(BigDecimal.ZERO) != 0) {
            notes.add("cash_balance discrepancy: cached=" + cached.getCashBalance().toPlainString()
                + ", ledger=" + derived.cashBalance().toPlainString());
        }
        if (marginDiff.compareTo(BigDecimal.ZERO) != 0) {
            notes.add("locked_margin discrepancy: cached=" + cached.getLockedMargin().toPlainString()
                + ", ledger=" + derived.lockedMargin().toPlainString());
        }
        if (availDiff.compareTo(BigDecimal.ZERO) != 0) {
            notes.add("available_balance discrepancy: cached=" + cached.getAvailableBalance().toPlainString()
                + ", ledger=" + derived.availableBalance().toPlainString());
        }
        if (pnlDiff.compareTo(BigDecimal.ZERO) != 0) {
            notes.add("realized_net_pnl_cumulative discrepancy: cached=" + cached.getRealizedNetPnlCumulative().toPlainString()
                + ", ledger=" + derived.realizedNetPnl().toPlainString());
        }
        if (equityDiff.compareTo(BigDecimal.ZERO) != 0) {
            notes.add("total_equity_currency discrepancy: cached=" + cached.getTotalEquityCurrency().toPlainString()
                + ", ledger=" + ledgerEquity.toPlainString());
        }
        if (!cursorSynced) {
            notes.add("last_reconciled_tx_id cursor mismatch: cached=" + cached.getLastReconciledTxId()
                + ", ledgerLatest=" + derived.latestTxId());
        }

        boolean balanced = notes.isEmpty();

        String cachedCursorUuid = cached.getLastReconciledTxId() == null ? null
            : portfolioTransactionRepository.findById(cached.getLastReconciledTxId())
                .map(tx -> tx.getExternalUuid().toString()).orElse(null);
        String ledgerLatestUuid = derived.latestTxUuid() == null ? null : derived.latestTxUuid().toString();

        String safeCorr = PortfolioAccountingSupport.resolveCorrelationId(correlationId);
        securityAuditService.recordSecurityAndAudit(
            portfolio.getUser(),
            AuditActorType.USER,
            null,
            balanced ? "RECONCILIATION_EXECUTED" : "RECONCILIATION_DISCREPANCY_DETECTED",
            balanced ? SecurityEventSeverity.INFO : SecurityEventSeverity.WARNING,
            SecurityEventOutcome.SUCCESS,
            "PortfolioBalance",
            portfolio.getExternalUuid().toString(),
            balanced
                ? "Reconciled " + portfolio.getAccountScope() + " portfolio (" + currency + ") cleanly across " + derived.transactionCount() + " tx"
                : "Detected reconciliation discrepancy on " + portfolio.getAccountScope() + " portfolio (" + currency + "): " + String.join("; ", notes),
            null,
            Map.of(
                "balanced", balanced,
                "cursorSynced", cursorSynced,
                "cashDiscrepancy", cashDiff.toPlainString(),
                "scannedTransactions", derived.transactionCount()
            ),
            sourceIp,
            safeCorr
        );

        return new ReconciliationReportResponse(
            portfolio.getExternalUuid().toString(),
            portfolio.getAccountScope(),
            currency,
            balanced,
            cursorSynced,
            cached.getCashBalance(),
            derived.cashBalance(),
            cashDiff,
            cached.getLockedMargin(),
            derived.lockedMargin(),
            marginDiff,
            cached.getAvailableBalance(),
            derived.availableBalance(),
            availDiff,
            cached.getRealizedNetPnlCumulative(),
            derived.realizedNetPnl(),
            pnlDiff,
            cached.getTotalEquityCurrency(),
            ledgerEquity,
            equityDiff,
            cachedCursorUuid,
            ledgerLatestUuid,
            derived.transactionCount(),
            List.copyOf(notes),
            utcClock.instant()
        );
    }
}
