package com.algoforge.service.execution.paper;

import com.algoforge.common.api.PagedData;
import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.exception.ResourceNotFoundException;
import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.entity.OutboxEventEntity;
import com.algoforge.entity.PaperDailyPnlEntity;
import com.algoforge.entity.PaperOrderEntity;
import com.algoforge.entity.PaperOrderFillEntity;
import com.algoforge.entity.PaperPortfolioSnapshotEntity;
import com.algoforge.entity.PaperPositionEntity;
import com.algoforge.entity.PaperReconciliationRunEntity;
import com.algoforge.entity.PortfolioBalanceEntity;
import com.algoforge.entity.PortfolioEntity;
import com.algoforge.entity.PortfolioTransactionEntity;
import com.algoforge.enums.AccountScope;
import com.algoforge.enums.AuditActorType;
import com.algoforge.enums.OperationalAlertSeverity;
import com.algoforge.enums.OrderIntent;
import com.algoforge.enums.OrderStatus;
import com.algoforge.enums.OutboxPublishStatus;
import com.algoforge.enums.PaperReconciliationStatus;
import com.algoforge.enums.PositionStatus;
import com.algoforge.enums.SecurityEventOutcome;
import com.algoforge.enums.SecurityEventSeverity;
import com.algoforge.repository.OutboxEventRepository;
import com.algoforge.repository.PaperDailyPnlRepository;
import com.algoforge.repository.PaperOrderFillRepository;
import com.algoforge.repository.PaperOrderRepository;
import com.algoforge.repository.PaperPortfolioSnapshotRepository;
import com.algoforge.repository.PaperPositionRepository;
import com.algoforge.repository.PaperReconciliationRunRepository;
import com.algoforge.repository.PaperTradingSessionRepository;
import com.algoforge.repository.PortfolioBalanceRepository;
import com.algoforge.repository.PortfolioRepository;
import com.algoforge.repository.PortfolioTransactionRepository;
import com.algoforge.service.audit.SecurityAuditService;
import com.algoforge.service.execution.paper.dto.PaperOperationsDtos.PaperDailyPnlRecordResponse;
import com.algoforge.service.execution.paper.dto.PaperOperationsDtos.PaperOperationalReconciliationRunResponse;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.PaperReconciliationReportResponse;
import com.algoforge.service.portfolio.DailyPnlService;
import com.algoforge.service.portfolio.dto.PortfolioDtos.DailyPnlResponse;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/**
 * Workstream E: Persisted daily accounting reconciliation across orders, fills, positions,
 * snapshots, ledger balances, funding, and fees, plus idempotent upsert of {@code paper_daily_pnl}
 * and fail-closed entry gating on unresolved {@code DISCREPANCY_BLOCKED} runs.
 */
@Service
public class PaperOperationalReconciliationService {

    private static final ZoneId IST_ZONE = ZoneId.of("Asia/Kolkata");
    private static final BigDecimal TOLERANCE = new BigDecimal("0.01000000");

    private final PortfolioRepository portfolioRepository;
    private final PortfolioBalanceRepository balanceRepository;
    private final PaperOrderRepository paperOrderRepository;
    private final PaperOrderFillRepository fillRepository;
    private final PaperPositionRepository paperPositionRepository;
    private final PaperTradingSessionRepository sessionRepository;
    private final PaperPortfolioSnapshotRepository snapshotRepository;
    private final PaperDailyPnlRepository dailyPnlRepository;
    private final PaperReconciliationRunRepository reconciliationRunRepository;
    private final OutboxEventRepository outboxEventRepository;
    private final PortfolioTransactionRepository portfolioTransactionRepository;
    private final PaperTradingReconciliationService paperTradingReconciliationService;
    private final DailyPnlService dailyPnlService;
    private final PaperOperationalNotificationService notificationService;
    private final PaperEvidenceCollectionService evidenceService;
    private final SecurityAuditService securityAuditService;
    private final ObjectMapper objectMapper;
    private final Clock utcClock;

    public PaperOperationalReconciliationService(
        PortfolioRepository portfolioRepository,
        PortfolioBalanceRepository balanceRepository,
        PaperOrderRepository paperOrderRepository,
        PaperOrderFillRepository fillRepository,
        PaperPositionRepository paperPositionRepository,
        PaperTradingSessionRepository sessionRepository,
        PaperPortfolioSnapshotRepository snapshotRepository,
        PaperDailyPnlRepository dailyPnlRepository,
        PaperReconciliationRunRepository reconciliationRunRepository,
        OutboxEventRepository outboxEventRepository,
        PortfolioTransactionRepository portfolioTransactionRepository,
        PaperTradingReconciliationService paperTradingReconciliationService,
        DailyPnlService dailyPnlService,
        PaperOperationalNotificationService notificationService,
        PaperEvidenceCollectionService evidenceService,
        SecurityAuditService securityAuditService,
        ObjectMapper objectMapper,
        Clock utcClock
    ) {
        this.portfolioRepository = portfolioRepository;
        this.balanceRepository = balanceRepository;
        this.paperOrderRepository = paperOrderRepository;
        this.fillRepository = fillRepository;
        this.paperPositionRepository = paperPositionRepository;
        this.sessionRepository = sessionRepository;
        this.snapshotRepository = snapshotRepository;
        this.dailyPnlRepository = dailyPnlRepository;
        this.reconciliationRunRepository = reconciliationRunRepository;
        this.outboxEventRepository = outboxEventRepository;
        this.portfolioTransactionRepository = portfolioTransactionRepository;
        this.paperTradingReconciliationService = paperTradingReconciliationService;
        this.dailyPnlService = dailyPnlService;
        this.notificationService = notificationService;
        this.evidenceService = evidenceService;
        this.securityAuditService = securityAuditService;
        this.objectMapper = objectMapper;
        this.utcClock = utcClock;
    }

    @Transactional
    @PreAuthorize("hasAnyAuthority('PAPER_TRADE_EXECUTE','AUDIT_READ')")
    public PaperOperationalReconciliationRunResponse runOperationalReconciliation(
        UUID portfolioUuid,
        LocalDate istDate,
        String rawCurrency,
        Long actorUserId,
        boolean canAuditRead,
        String sourceIp,
        String correlationId
    ) {
        Instant nowUtc = utcClock.instant();
        String corrId = PaperTradingSupport.resolveCorrelationId(correlationId);
        PortfolioEntity portfolio = portfolioRepository.findByExternalUuidForUpdate(portfolioUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Paper portfolio was not found."));
        if (portfolio.getAccountScope() != AccountScope.PAPER) {
            throw new BusinessRuleViolationException("PAPER_SCOPE_REQUIRED", "Reconciliation requires a PAPER portfolio.");
        }
        PaperTradingSupport.enforcePortfolioReadable(
            portfolio, actorUserId, canAuditRead, "You do not have permission to run paper reconciliation."
        );

        String currency = PaperTradingSupport.resolveCurrency(rawCurrency, portfolio);
        LocalDate targetDate = istDate != null ? istDate : LocalDate.ofInstant(nowUtc, IST_ZONE);

        List<String> discrepancies = new ArrayList<>();
        int ordersChecked = 0;
        int fillsChecked = 0;
        int positionsChecked = 0;
        int snapshotsChecked = 0;
        int ambiguousOrders = 0;

        BigDecimal totalPositionRealizedNet = PaperTradingSupport.ZERO_8;
        BigDecimal totalPositionUnrealized = PaperTradingSupport.ZERO_8;

        // 1. Orders vs Fills consistency
        int orderPage = 0;
        while (true) {
            Page<PaperOrderEntity> orders = paperOrderRepository.findByPaperTradingSession_Portfolio_IdOrderByCreatedAtUtcDescIdDesc(
                portfolio.getId(), PageRequest.of(orderPage++, PaperTradingSupport.STREAM_BATCH)
            );
            for (PaperOrderEntity ord : orders.getContent()) {
                ordersChecked++;
                if (outboxEventRepository.findByIdempotencyKey("paper-unknown:" + ord.getId())
                    .map(o -> o.getPublishStatus() == OutboxPublishStatus.PENDING)
                    .orElse(false)) {
                    ambiguousOrders++;
                    discrepancies.add("Ambiguous recovery lock active on order " + ord.getExternalUuid());
                }
                BigDecimal fillQtySum = PaperTradingSupport.ZERO_12;
                int fPage = 0;
                while (true) {
                    Slice<PaperOrderFillEntity> fills = fillRepository.findByPaperOrder_IdOrderByFilledAtUtcAscIdAsc(
                        ord.getId(), PageRequest.of(fPage++, PaperTradingSupport.STREAM_BATCH)
                    );
                    for (PaperOrderFillEntity fill : fills.getContent()) {
                        fillsChecked++;
                        fillQtySum = fillQtySum.add(fill.getFillQty());
                    }
                    if (!fills.hasNext()) {
                        break;
                    }
                }
                if (fillQtySum.compareTo(ord.getFilledQuantity()) != 0) {
                    discrepancies.add("Order " + ord.getExternalUuid() + " filled_quantity="
                        + ord.getFilledQuantity() + " != sum(fills)=" + fillQtySum);
                }
                if (ord.getQuantity().subtract(ord.getFilledQuantity()).compareTo(ord.getRemainingQuantity()) != 0) {
                    discrepancies.add("Order " + ord.getExternalUuid() + " quantity invariant violated.");
                }
                if (ord.getStatus() == OrderStatus.FILLED && ord.getRemainingQuantity().compareTo(BigDecimal.ZERO) != 0) {
                    discrepancies.add("FILLED order " + ord.getExternalUuid() + " has non-zero remainingQuantity.");
                }
                if (ord.getPaperTradingSession().getPortfolio().getAccountScope() != AccountScope.PAPER
                    || !ord.getPaperTradingSession().getPortfolio().getId().equals(portfolio.getId())) {
                    discrepancies.add("PAPER scope isolation violation on order " + ord.getExternalUuid());
                }
                if (ord.getIntent() == OrderIntent.ENTRY
                    && (ord.getStatus() == OrderStatus.CREATED
                        || ord.getStatus() == OrderStatus.SUBMITTED
                        || ord.getStatus() == OrderStatus.ACKNOWLEDGED)) {
                    String resKey = "risk-res:" + portfolio.getId() + ":" + ord.getIdempotencyKey();
                    outboxEventRepository.findByIdempotencyKey(resKey).ifPresent(res -> {
                        if (res.getPublishStatus() != OutboxPublishStatus.PENDING) {
                            discrepancies.add("Pending ENTRY order " + ord.getExternalUuid()
                                + " has non-PENDING RISK_RESERVATION status (" + res.getPublishStatus() + ").");
                        }
                    });
                }
            }
            if (!orders.hasNext()) {
                break;
            }
        }

        // 2. Positions & cumulative accounting check
        int closedCountForDay = 0;
        int winningCountForDay = 0;
        Instant dayStartUtc = targetDate.atStartOfDay(IST_ZONE).toInstant();
        Instant dayEndUtc = targetDate.plusDays(1).atStartOfDay(IST_ZONE).toInstant();

        int posPage = 0;
        while (true) {
            Page<PaperPositionEntity> positions = paperPositionRepository.findByPortfolio_IdOrderByOpenedAtUtcDescIdDesc(
                portfolio.getId(), PageRequest.of(posPage++, PaperTradingSupport.STREAM_BATCH)
            );
            for (PaperPositionEntity pos : positions.getContent()) {
                positionsChecked++;
                if (pos.getQuantity().compareTo(BigDecimal.ZERO) < 0) {
                    discrepancies.add("Negative position quantity on " + pos.getExternalUuid());
                }
                if (pos.getStatus() == PositionStatus.OPEN && pos.getQuantity().compareTo(BigDecimal.ZERO) == 0) {
                    discrepancies.add("OPEN position " + pos.getExternalUuid() + " has zero quantity.");
                }
                if (pos.getStatus() == PositionStatus.CLOSED && pos.getClosedAtUtc() != null
                    && !pos.getClosedAtUtc().isBefore(dayStartUtc) && pos.getClosedAtUtc().isBefore(dayEndUtc)) {
                    closedCountForDay++;
                    if (pos.getNetPnlCumulative().compareTo(BigDecimal.ZERO) > 0) {
                        winningCountForDay++;
                    }
                }
                BigDecimal realizedNet = pos.getRealizedGrossPnl()
                    .subtract(pos.getPostedFees())
                    .add(pos.getPostedFundingSigned());
                totalPositionRealizedNet = totalPositionRealizedNet.add(realizedNet);
                totalPositionUnrealized = totalPositionUnrealized.add(pos.getUnrealizedGrossPnl());
            }
            if (!positions.hasNext()) {
                break;
            }
        }

        // 3. Portfolio balance vs Portfolio Ledger, Dual-Ledger Paper/Portfolio, Positions & Active Risk Reservations
        PaperReconciliationReportResponse dualLedgerReport = paperTradingReconciliationService
            .computeReadOnlySnapshotAuthorized(portfolioUuid, currency, actorUserId, canAuditRead);
        if (!dualLedgerReport.balanced() && dualLedgerReport.discrepancyNotes() != null) {
            for (String note : dualLedgerReport.discrepancyNotes()) {
                if (!discrepancies.contains(note)) {
                    discrepancies.add("DUAL_LEDGER_CHECK: " + note);
                }
            }
        }

        Slice<PaperPortfolioSnapshotEntity> latestSnaps = snapshotRepository.findByPortfolio_IdOrderByCapturedAtUtcDescIdDesc(
            portfolio.getId(), PageRequest.of(0, 10)
        );
        snapshotsChecked = latestSnaps.getNumberOfElements();
        if (!latestSnaps.isEmpty()) {
            PaperPortfolioSnapshotEntity latest = latestSnaps.getContent().get(0);
            if (latest.getVirtualEquity().compareTo(BigDecimal.ZERO) < 0) {
                discrepancies.add("Latest paper portfolio snapshot has negative equity.");
            }
        }

        LedgerTotals ledgerTotals = computePortfolioLedgerTotals(portfolio.getId(), currency);
        PortfolioBalanceEntity balance = balanceRepository.findByPortfolio_IdAndCurrency(portfolio.getId(), currency)
            .orElse(null);

        boolean hasAnyPortfolioTransactions = ledgerTotals.txCount() > 0
            || portfolioTransactionRepository.existsByPortfolio_Id(portfolio.getId());
        boolean hasOtherCurrencyBalances = !balanceRepository.findByPortfolio_Id(portfolio.getId()).isEmpty();
        boolean hasSessions = sessionRepository.existsByPortfolio_Id(portfolio.getId());
        boolean hasPendingReservations = outboxEventRepository.existsByAggregateTypeAndAggregateIdAndPublishStatus(
            "RISK_RESERVATION", portfolio.getId(), OutboxPublishStatus.PENDING
        );
        boolean requiresBalanceRecord = hasAnyPortfolioTransactions
            || hasOtherCurrencyBalances
            || hasSessions
            || ordersChecked > 0
            || fillsChecked > 0
            || positionsChecked > 0
            || dualLedgerReport.checkedPaperTxCount() > 0
            || snapshotsChecked > 0
            || hasPendingReservations;

        if (balance == null) {
            if (requiresBalanceRecord) {
                discrepancies.add("Missing mandatory portfolio_balances record for initialized/active PAPER portfolio "
                    + portfolio.getExternalUuid() + " in currency " + currency
                    + " (ledgerCash=" + ledgerTotals.cash().toPlainString()
                    + ", ledgerLockedMargin=" + ledgerTotals.locked().toPlainString()
                    + ", ledgerRealizedPnl=" + ledgerTotals.realized().toPlainString() + ").");
                if (totalPositionUnrealized.abs().compareTo(TOLERANCE) > 0) {
                    discrepancies.add("Missing portfolio balance cannot verify non-zero position unrealized P&L ("
                        + totalPositionUnrealized.toPlainString() + ").");
                }
            }
        } else {
            BigDecimal unrealizedDiff = balance.getUnrealizedGrossPnlCurrent().subtract(totalPositionUnrealized).abs();
            if (unrealizedDiff.compareTo(TOLERANCE) > 0) {
                discrepancies.add("Portfolio unrealized P&L mismatch vs paper_positions (diff=" + unrealizedDiff + ")");
            }
            verifyPortfolioCashAndMarginVsLedger(balance, ledgerTotals, discrepancies);
        }

        verifyActiveRiskReservations(portfolio.getId(), discrepancies);

        // 4. Upsert deterministic IST daily P&L record in paper_daily_pnl without duplicate rows
        DailyPnlResponse istDaily = dailyPnlService.computeDailyPnl(
            portfolioUuid, targetDate, currency, actorUserId, canAuditRead
        );
        upsertDailyPnl(portfolio, targetDate, currency, istDaily, closedCountForDay, winningCountForDay);

        PaperReconciliationStatus finalStatus = discrepancies.isEmpty()
            ? PaperReconciliationStatus.BALANCED
            : PaperReconciliationStatus.DISCREPANCY_BLOCKED;

        PaperReconciliationRunEntity run = new PaperReconciliationRunEntity();
        run.setExternalUuid(UuidV7Generator.generate());
        run.setPortfolio(portfolio);
        run.setReconciliationDateIst(targetDate);
        run.setCurrency(currency);
        run.setStatus(finalStatus);
        run.setOrdersChecked(ordersChecked);
        run.setFillsChecked(fillsChecked);
        run.setPositionsChecked(positionsChecked);
        run.setSnapshotsChecked(snapshotsChecked);
        run.setAmbiguousOrdersCount(ambiguousOrders);
        run.setDiscrepancyCount(discrepancies.size());
        run.setDiscrepanciesJson(toJson(discrepancies));
        run.setCorrelationId(corrId);
        run.setReconciledAtUtc(nowUtc);
        PaperReconciliationRunEntity saved = reconciliationRunRepository.saveAndFlush(run);

        evidenceService.recordEvidence(
            portfolio, null, null,
            "RECONCILIATION_" + finalStatus.name(),
            saved.getExternalUuid().toString(),
            corrId,
            Map.of(
                "dateIst", targetDate.toString(),
                "status", finalStatus.name(),
                "ordersChecked", ordersChecked,
                "fillsChecked", fillsChecked,
                "positionsChecked", positionsChecked,
                "discrepancyCount", discrepancies.size(),
                "istDailyNetPnl", istDaily.dailyNetPnl().toPlainString()
            ),
            null
        );

        securityAuditService.recordSecurityAndAudit(
            portfolio.getUser(), AuditActorType.RISK_ENGINE, null,
            "PAPER_OPERATIONAL_RECONCILIATION",
            finalStatus == PaperReconciliationStatus.BALANCED ? SecurityEventSeverity.INFO : SecurityEventSeverity.CRITICAL,
            finalStatus == PaperReconciliationStatus.BALANCED ? SecurityEventOutcome.SUCCESS : SecurityEventOutcome.FAILURE,
            "PAPER_RECONCILIATION_RUN", saved.getExternalUuid().toString(),
            "Paper operational reconciliation status=" + finalStatus + ", discrepancies=" + discrepancies.size(),
            null, Map.of("dateIst", targetDate.toString(), "discrepancies", discrepancies.size()),
            sourceIp, corrId
        );

        if (finalStatus == PaperReconciliationStatus.DISCREPANCY_BLOCKED) {
            notificationService.emitOperationalAlert(
                portfolio.getUser().getId(),
                "PAPER_RECONCILIATION_BLOCKED",
                OperationalAlertSeverity.CRITICAL,
                "PAPER_RECONCILIATION_ENGINE",
                "CRITICAL: Paper Daily Accounting Discrepancy Detected",
                "Reconciliation on " + targetDate + " found " + discrepancies.size()
                    + " discrepancy(ies). Unsafe new paper entries are blocked until resolved.",
                Map.of("portfolioUuid", portfolio.getExternalUuid().toString(), "discrepancies", discrepancies),
                "recon-block:" + saved.getExternalUuid(),
                corrId,
                null,
                null,
                null
            );
        }

        return toRunResponse(saved, discrepancies);
    }

    /**
     * Read-only fast precheck gate for early feedback.
     */
    @Transactional(readOnly = true)
    public void assertPortfolioNotBlocked(Long portfolioId) {
        Optional<PaperReconciliationRunEntity> latest = reconciliationRunRepository
            .findTop1ByPortfolio_IdOrderByReconciledAtUtcDescIdDesc(portfolioId);
        verifyReconciliationNotBlocked(latest.orElse(null));
    }

    /**
     * Authoritative locking check inside entry order creation (caller must already hold {@code portfolios}
     * {@code FOR UPDATE}). Uses {@code FOR UPDATE} current read on latest reconciliation run.
     */
    @Transactional
    public void assertPortfolioNotBlockedAuthoritative(Long portfolioId) {
        List<PaperReconciliationRunEntity> runs = reconciliationRunRepository
            .findByPortfolioIdOrderByLatestForUpdate(portfolioId, PageRequest.of(0, 1));
        verifyReconciliationNotBlocked(runs.isEmpty() ? null : runs.get(0));
    }

    private static void verifyReconciliationNotBlocked(PaperReconciliationRunEntity latest) {
        if (latest != null && latest.getStatus() == PaperReconciliationStatus.DISCREPANCY_BLOCKED) {
            throw new BusinessRuleViolationException(
                "PAPER_RECONCILIATION_DISCREPANCY_BLOCKED",
                "New paper entries blocked: latest reconciliation (" + latest.getExternalUuid()
                    + ") reported DISCREPANCY_BLOCKED with " + latest.getDiscrepancyCount() + " issue(s)."
            );
        }
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('PAPER_READ')")
    public Optional<PaperOperationalReconciliationRunResponse> getLatestReconciliation(
        UUID portfolioUuid,
        Long actorUserId,
        boolean canAuditRead
    ) {
        PortfolioEntity portfolio = portfolioRepository.findByExternalUuid(portfolioUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Paper portfolio was not found."));
        PaperTradingSupport.enforcePortfolioReadable(
            portfolio, actorUserId, canAuditRead, "You do not have permission to view reconciliation runs."
        );
        return reconciliationRunRepository.findTop1ByPortfolio_IdOrderByReconciledAtUtcDescIdDesc(portfolio.getId())
            .map(r -> toRunResponse(r, parseDiscrepancies(r.getDiscrepanciesJson())));
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('PAPER_READ')")
    public PagedData<PaperDailyPnlRecordResponse> listDailyPnl(
        UUID portfolioUuid,
        String rawCurrency,
        Long actorUserId,
        boolean canAuditRead,
        Pageable pageable
    ) {
        PortfolioEntity portfolio = portfolioRepository.findByExternalUuid(portfolioUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Paper portfolio was not found."));
        PaperTradingSupport.enforcePortfolioReadable(
            portfolio, actorUserId, canAuditRead, "You do not have permission to view paper daily P&L."
        );
        String currency = PaperTradingSupport.resolveCurrency(rawCurrency, portfolio);
        Page<PaperDailyPnlEntity> page = dailyPnlRepository.findByPortfolio_IdAndSettlementCurrencyOrderByPnlDateDesc(
            portfolio.getId(), currency, pageable
        );
        return PagedData.fromPage(page, e -> new PaperDailyPnlRecordResponse(
            e.getPnlDate(),
            e.getSettlementCurrency(),
            e.getRealizedGrossPnl(),
            e.getUnrealizedGrossDelta(),
            e.getPostedTradingFees(),
            e.getPostedFundingSigned(),
            e.getNetPnl(),
            e.getTradesCount(),
            e.getWinningTrades(),
            e.getUpdatedAtUtc()
        ));
    }

    private LedgerTotals computePortfolioLedgerTotals(Long portfolioId, String currency) {
        BigDecimal ledgerCash = PaperTradingSupport.ZERO_8;
        BigDecimal ledgerLocked = PaperTradingSupport.ZERO_8;
        BigDecimal ledgerRealized = PaperTradingSupport.ZERO_8;
        Long latestTxId = null;
        long txCount = 0L;
        long afterId = 0L;
        while (true) {
            Slice<PortfolioTransactionEntity> slice = portfolioTransactionRepository
                .findByPortfolio_IdAndSettlementCurrencyAndIdGreaterThanOrderByIdAsc(
                    portfolioId, currency, afterId, PageRequest.of(0, PaperTradingSupport.STREAM_BATCH)
                );
            List<PortfolioTransactionEntity> batch = slice.getContent();
            if (batch.isEmpty()) {
                break;
            }
            for (PortfolioTransactionEntity tx : batch) {
                ledgerCash = ledgerCash.add(tx.getSignedAmountSettlement());
                ledgerLocked = ledgerLocked.add(tx.getMarginDeltaSettlement());
                if (Boolean.TRUE.equals(tx.getCountsTowardTradingPnl())) {
                    ledgerRealized = ledgerRealized.add(tx.getSignedAmountSettlement());
                }
                latestTxId = tx.getId();
                afterId = tx.getId();
                txCount++;
            }
            if (!slice.hasNext()) {
                break;
            }
        }
        BigDecimal ledgerAvailable = ledgerCash.subtract(ledgerLocked).setScale(8, RoundingMode.HALF_UP);
        return new LedgerTotals(ledgerCash, ledgerLocked, ledgerAvailable, ledgerRealized, latestTxId, txCount);
    }

    private void verifyPortfolioCashAndMarginVsLedger(
        PortfolioBalanceEntity balance,
        LedgerTotals ledger,
        List<String> discrepancies
    ) {
        if (balance.getCashBalance().subtract(ledger.cash()).abs().compareTo(TOLERANCE) > 0) {
            discrepancies.add("Cash balance mismatch vs portfolio_transactions: cash="
                + balance.getCashBalance().toPlainString() + " vs ledger=" + ledger.cash().toPlainString());
        }
        if (balance.getLockedMargin().subtract(ledger.locked()).abs().compareTo(TOLERANCE) > 0) {
            discrepancies.add("Locked margin mismatch vs portfolio_transactions: locked="
                + balance.getLockedMargin().toPlainString() + " vs ledger=" + ledger.locked().toPlainString());
        }
        if (balance.getAvailableBalance().subtract(ledger.available()).abs().compareTo(TOLERANCE) > 0) {
            discrepancies.add("Available balance mismatch vs portfolio_transactions: available="
                + balance.getAvailableBalance().toPlainString() + " vs ledger=" + ledger.available().toPlainString());
        }
        if (balance.getRealizedNetPnlCumulative().subtract(ledger.realized()).abs().compareTo(TOLERANCE) > 0) {
            discrepancies.add("Realized net P&L mismatch vs portfolio_transactions: realized="
                + balance.getRealizedNetPnlCumulative().toPlainString() + " vs ledger=" + ledger.realized().toPlainString());
        }
        boolean cursorMismatch = (ledger.latestTxId() != null && !ledger.latestTxId().equals(balance.getLastReconciledTxId()))
            || (ledger.latestTxId() == null && balance.getLastReconciledTxId() != null);
        if (cursorMismatch) {
            discrepancies.add("Balance lastReconciledTxId cursor mismatch: cached="
                + balance.getLastReconciledTxId() + " vs ledgerLatest=" + ledger.latestTxId());
        }
    }

    private record LedgerTotals(
        BigDecimal cash,
        BigDecimal locked,
        BigDecimal available,
        BigDecimal realized,
        Long latestTxId,
        long txCount
    ) {
    }

    private void verifyActiveRiskReservations(Long portfolioId, List<String> discrepancies) {
        String expectedPrefix = "risk-res:" + portfolioId + ":";
        long afterId = 0L;
        while (true) {
            Slice<OutboxEventEntity> slice = outboxEventRepository
                .findByAggregateTypeAndAggregateIdAndPublishStatusAndIdGreaterThanOrderByIdAsc(
                    "RISK_RESERVATION", portfolioId, OutboxPublishStatus.PENDING, afterId,
                    PageRequest.of(0, PaperTradingSupport.STREAM_BATCH)
                );
            List<OutboxEventEntity> batch = slice.getContent();
            if (batch.isEmpty()) {
                break;
            }
            for (OutboxEventEntity ev : batch) {
                afterId = ev.getId();
                String key = ev.getIdempotencyKey();
                if (key == null || !key.startsWith(expectedPrefix)) {
                    discrepancies.add("Invalid PENDING RISK_RESERVATION idempotencyKey format: " + key);
                    continue;
                }
                String orderIdempKey = key.substring(expectedPrefix.length());
                Optional<PaperOrderEntity> orderOpt = paperOrderRepository.findByIdempotencyKey(orderIdempKey);
                if (orderOpt.isEmpty() || !PaperTradingSupport.OPEN_ORDER_STATUSES.contains(orderOpt.get().getStatus())) {
                    discrepancies.add("Orphan/stale PENDING RISK_RESERVATION lock '" + key
                        + "' has no active open paper order.");
                }
            }
            if (!slice.hasNext()) {
                break;
            }
        }
    }

    private void upsertDailyPnl(
        PortfolioEntity portfolio,
        LocalDate dateIst,
        String currency,
        DailyPnlResponse istDaily,
        int closedCountForDay,
        int winningCountForDay
    ) {
        PaperDailyPnlEntity record = dailyPnlRepository.findForUpdate(portfolio.getId(), dateIst, currency)
            .orElseGet(() -> {
                PaperDailyPnlEntity created = new PaperDailyPnlEntity();
                created.setPortfolio(portfolio);
                created.setPnlDate(dateIst);
                created.setSettlementCurrency(currency);
                return created;
            });
        record.setRealizedGrossPnl(istDaily.realizedGrossPnl().setScale(8, RoundingMode.HALF_UP));
        record.setUnrealizedGrossDelta(istDaily.unrealizedGrossDelta().setScale(8, RoundingMode.HALF_UP));
        record.setPostedTradingFees(istDaily.postedTradingFees().setScale(8, RoundingMode.HALF_UP));
        record.setPostedFundingSigned(istDaily.postedFundingSigned().setScale(8, RoundingMode.HALF_UP));
        record.setNetPnl(istDaily.dailyNetPnl().setScale(8, RoundingMode.HALF_UP));
        record.setTradesCount(closedCountForDay);
        record.setWinningTrades(winningCountForDay);
        dailyPnlRepository.saveAndFlush(record);
    }

    private PaperOperationalReconciliationRunResponse toRunResponse(
        PaperReconciliationRunEntity r,
        List<String> discrepancies
    ) {
        return new PaperOperationalReconciliationRunResponse(
            r.getExternalUuid().toString(),
            r.getPortfolio().getExternalUuid().toString(),
            r.getReconciliationDateIst(),
            r.getCurrency(),
            r.getStatus(),
            r.getStatus() == PaperReconciliationStatus.DISCREPANCY_BLOCKED,
            r.getOrdersChecked(),
            r.getFillsChecked(),
            r.getPositionsChecked(),
            r.getSnapshotsChecked(),
            r.getAmbiguousOrdersCount(),
            r.getDiscrepancyCount(),
            discrepancies,
            r.getCorrelationId(),
            r.getReconciledAtUtc()
        );
    }

    private String toJson(List<String> discrepancies) {
        try {
            return objectMapper.writeValueAsString(discrepancies);
        } catch (JacksonException ex) {
            return "[]";
        }
    }

    @SuppressWarnings("unchecked")
    private List<String> parseDiscrepancies(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, List.class);
        } catch (JacksonException ex) {
            return List.of();
        }
    }
}
