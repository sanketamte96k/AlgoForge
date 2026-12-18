package com.algoforge.service.execution.paper;

import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.exception.ResourceNotFoundException;
import com.algoforge.entity.PaperOrderEntity;
import com.algoforge.entity.PaperPortfolioRiskWatermarkEntity;
import com.algoforge.entity.PaperPortfolioSnapshotEntity;
import com.algoforge.entity.PaperPositionEntity;
import com.algoforge.entity.PaperTradingSessionEntity;
import com.algoforge.entity.PortfolioBalanceEntity;
import com.algoforge.entity.PortfolioEntity;
import com.algoforge.enums.AccountScope;
import com.algoforge.enums.AuditActorType;
import com.algoforge.enums.OrderStatus;
import com.algoforge.enums.PaperSessionStatus;
import com.algoforge.enums.PositionStatus;
import com.algoforge.enums.SecurityEventOutcome;
import com.algoforge.enums.SecurityEventSeverity;
import com.algoforge.repository.PaperOrderRepository;
import com.algoforge.repository.PaperPortfolioRiskWatermarkRepository;
import com.algoforge.repository.PaperPortfolioSnapshotRepository;
import com.algoforge.repository.PaperPositionRepository;
import com.algoforge.repository.PaperTradingSessionRepository;
import com.algoforge.repository.PortfolioBalanceRepository;
import com.algoforge.repository.PortfolioRepository;
import com.algoforge.service.audit.SecurityAuditService;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.PaperTradingMetricsResponse;
import com.algoforge.service.portfolio.DailyPnlService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Computes bounded paper-trading performance metrics, captures append-only
 * {@code paper_portfolio_snapshots}, and delegates IST-aligned Daily Net P&amp;L cleanly
 * to {@link DailyPnlService}.
 */
@Service
public class PaperTradingMetricsService {

    private static final ZoneId IST_ZONE = ZoneId.of("Asia/Kolkata");

    private final PortfolioRepository portfolioRepository;
    private final PortfolioBalanceRepository balanceRepository;
    private final PaperTradingSessionRepository sessionRepository;
    private final PaperOrderRepository paperOrderRepository;
    private final PaperPositionRepository paperPositionRepository;
    private final PaperPortfolioSnapshotRepository snapshotRepository;
    private final PaperPortfolioRiskWatermarkRepository watermarkRepository;
    private final DailyPnlService dailyPnlService;
    private final SecurityAuditService securityAuditService;
    private final Clock utcClock;

    public PaperTradingMetricsService(
        PortfolioRepository portfolioRepository,
        PortfolioBalanceRepository balanceRepository,
        PaperTradingSessionRepository sessionRepository,
        PaperOrderRepository paperOrderRepository,
        PaperPositionRepository paperPositionRepository,
        PaperPortfolioSnapshotRepository snapshotRepository,
        PaperPortfolioRiskWatermarkRepository watermarkRepository,
        DailyPnlService dailyPnlService,
        SecurityAuditService securityAuditService,
        Clock utcClock
    ) {
        this.portfolioRepository = portfolioRepository;
        this.balanceRepository = balanceRepository;
        this.sessionRepository = sessionRepository;
        this.paperOrderRepository = paperOrderRepository;
        this.paperPositionRepository = paperPositionRepository;
        this.snapshotRepository = snapshotRepository;
        this.watermarkRepository = watermarkRepository;
        this.dailyPnlService = dailyPnlService;
        this.securityAuditService = securityAuditService;
        this.utcClock = utcClock;
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('PAPER_READ')")
    public PaperTradingMetricsResponse computeMetrics(
        UUID portfolioUuid,
        LocalDate istDate,
        String rawCurrency,
        Long actorUserId,
        boolean canAuditRead
    ) {
        PortfolioEntity portfolio = portfolioRepository.findByExternalUuid(portfolioUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Paper portfolio was not found."));
        if (portfolio.getAccountScope() != AccountScope.PAPER) {
            throw new BusinessRuleViolationException("PAPER_SCOPE_REQUIRED", "Only PAPER portfolios have paper metrics.");
        }
        PaperTradingSupport.enforcePortfolioReadable(
            portfolio, actorUserId, canAuditRead, "You do not have permission to view these paper metrics."
        );
        String currency = PaperTradingSupport.resolveCurrency(rawCurrency, portfolio);
        Instant nowUtc = utcClock.instant();
        LocalDate targetDate = istDate != null ? istDate : LocalDate.ofInstant(nowUtc, IST_ZONE);

        long totalSessions = 0L;
        long runningSessions = 0L;
        int page = 0;
        while (true) {
            Page<PaperTradingSessionEntity> slice = sessionRepository.findByPortfolio_IdOrderByCreatedAtUtcDescIdDesc(
                portfolio.getId(), PageRequest.of(page++, PaperTradingSupport.STREAM_BATCH)
            );
            for (PaperTradingSessionEntity s : slice.getContent()) {
                totalSessions++;
                if (s.getSessionStatus() == PaperSessionStatus.RUNNING) {
                    runningSessions++;
                }
            }
            if (!slice.hasNext()) {
                break;
            }
        }

        long totalOrders = 0L;
        long filledOrders = 0L;
        long cancelledOrRejectedOrders = 0L;
        page = 0;
        while (true) {
            Page<PaperOrderEntity> slice = paperOrderRepository.findByPaperTradingSession_Portfolio_IdOrderByCreatedAtUtcDescIdDesc(
                portfolio.getId(), PageRequest.of(page++, PaperTradingSupport.STREAM_BATCH)
            );
            for (PaperOrderEntity o : slice.getContent()) {
                totalOrders++;
                if (o.getStatus() == OrderStatus.FILLED) {
                    filledOrders++;
                } else if (o.getStatus() == OrderStatus.CANCELLED || o.getStatus() == OrderStatus.REJECTED) {
                    cancelledOrRejectedOrders++;
                }
            }
            if (!slice.hasNext()) {
                break;
            }
        }

        long openPositions = 0L;
        long closedPositions = 0L;
        BigDecimal realizedGross = PaperTradingSupport.ZERO_8;
        BigDecimal unrealizedGross = PaperTradingSupport.ZERO_8;
        BigDecimal fees = PaperTradingSupport.ZERO_8;
        BigDecimal funding = PaperTradingSupport.ZERO_8;

        page = 0;
        while (true) {
            Page<PaperPositionEntity> slice = paperPositionRepository.findByPortfolio_IdOrderByOpenedAtUtcDescIdDesc(
                portfolio.getId(), PageRequest.of(page++, PaperTradingSupport.STREAM_BATCH)
            );
            for (PaperPositionEntity p : slice.getContent()) {
                if (p.getStatus() == PositionStatus.OPEN) {
                    openPositions++;
                    if (p.getSettlementCurrency().equalsIgnoreCase(currency)) {
                        unrealizedGross = unrealizedGross.add(p.getUnrealizedGrossPnl());
                    }
                } else {
                    closedPositions++;
                }
                if (p.getSettlementCurrency().equalsIgnoreCase(currency)) {
                    realizedGross = realizedGross.add(p.getRealizedGrossPnl());
                    fees = fees.add(p.getPostedFees());
                    funding = funding.add(p.getPostedFundingSigned());
                }
            }
            if (!slice.hasNext()) {
                break;
            }
        }

        BigDecimal cumulativeNet = realizedGross
            .add(unrealizedGross)
            .subtract(fees)
            .add(funding)
            .setScale(8, RoundingMode.HALF_UP);

        BigDecimal istDailyNet = dailyPnlService
            .computeDailyPnl(portfolioUuid, targetDate, currency, actorUserId, canAuditRead)
            .dailyNetPnl();

        return new PaperTradingMetricsResponse(
            portfolio.getExternalUuid().toString(),
            currency,
            totalSessions,
            runningSessions,
            totalOrders,
            filledOrders,
            cancelledOrRejectedOrders,
            openPositions,
            closedPositions,
            realizedGross.setScale(8, RoundingMode.HALF_UP),
            unrealizedGross.setScale(8, RoundingMode.HALF_UP),
            fees.setScale(8, RoundingMode.HALF_UP),
            funding.setScale(8, RoundingMode.HALF_UP),
            cumulativeNet,
            istDailyNet.setScale(8, RoundingMode.HALF_UP),
            PaperTradingSupport.SIMULATION_LABEL,
            nowUtc
        );
    }

    @Transactional
    @PreAuthorize("hasAuthority('PAPER_TRADE_EXECUTE')")
    public void capturePortfolioSnapshot(
        UUID portfolioUuid,
        UUID sessionUuid,
        Long actorUserId,
        String sourceIp,
        String correlationId
    ) {
        PortfolioEntity portfolio = portfolioRepository.findByExternalUuidForUpdate(portfolioUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Paper portfolio was not found."));
        if (portfolio.getAccountScope() != AccountScope.PAPER) {
            throw new BusinessRuleViolationException("PAPER_SCOPE_REQUIRED", "Snapshots are strictly for PAPER portfolios.");
        }
        PaperTradingSupport.enforcePortfolioOwner(portfolio, actorUserId, "Only the owner may capture paper snapshots.");

        PaperTradingSessionEntity session = null;
        if (sessionUuid != null) {
            session = sessionRepository.findByExternalUuid(sessionUuid)
                .orElseThrow(() -> new ResourceNotFoundException("Paper trading session was not found."));
            if (!session.getPortfolio().getId().equals(portfolio.getId())) {
                throw new BusinessRuleViolationException("SESSION_PORTFOLIO_MISMATCH", "Session does not belong to portfolio.");
            }
        }

        String reporting = portfolio.getReportingCurrency();
        PortfolioBalanceEntity balance = balanceRepository.findByPortfolioIdAndCurrencyForUpdate(portfolio.getId(), reporting)
            .orElseThrow(() -> new ResourceNotFoundException("Portfolio reporting balance was not initialized."));

        BigDecimal openUnrealized = PaperTradingSupport.ZERO_8;
        int page = 0;
        while (true) {
            Page<PaperPositionEntity> slice = paperPositionRepository.findByPortfolio_IdAndStatusOrderByOpenedAtUtcDescIdDesc(
                portfolio.getId(), PositionStatus.OPEN, PageRequest.of(page++, PaperTradingSupport.STREAM_BATCH)
            );
            for (PaperPositionEntity p : slice.getContent()) {
                if (p.getSettlementCurrency().equalsIgnoreCase(reporting)) {
                    openUnrealized = openUnrealized.add(p.getUnrealizedGrossPnl());
                }
            }
            if (!slice.hasNext()) {
                break;
            }
        }

        PaperPortfolioSnapshotEntity snap = new PaperPortfolioSnapshotEntity();
        snap.setPortfolio(portfolio);
        snap.setPaperTradingSession(session);
        snap.setReportingCurrency(reporting);
        snap.setVirtualCashBalance(balance.getCashBalance());
        snap.setVirtualEquity(balance.getCashBalance().add(openUnrealized).setScale(8, RoundingMode.HALF_UP));
        snap.setUsedMargin(balance.getLockedMargin());
        snap.setFreeMargin(balance.getAvailableBalance());
        snap.setUnrealizedGrossPnl(openUnrealized.setScale(8, RoundingMode.HALF_UP));
        snap.setRealizedNetPnlCumulative(balance.getRealizedNetPnlCumulative());
        Instant capturedAtUtc = utcClock.instant();
        snap.setCapturedAtUtc(capturedAtUtc);
        PaperPortfolioSnapshotEntity savedSnap = snapshotRepository.saveAndFlush(snap);
        advanceRiskWatermark(portfolio, reporting, savedSnap, capturedAtUtc);

        securityAuditService.recordSecurityAndAudit(
            portfolio.getUser(), AuditActorType.SYSTEM, null,
            "PAPER_PORTFOLIO_SNAPSHOT_CAPTURED", SecurityEventSeverity.INFO, SecurityEventOutcome.SUCCESS,
            "PORTFOLIO", portfolio.getExternalUuid().toString(),
            "Captured virtual paper portfolio snapshot (" + reporting + ")",
            null, Map.of("virtualEquity", savedSnap.getVirtualEquity().toPlainString()),
            sourceIp, PaperTradingSupport.resolveCorrelationId(correlationId)
        );
    }

    private void advanceRiskWatermark(
        PortfolioEntity portfolio,
        String currency,
        PaperPortfolioSnapshotEntity newSnap,
        Instant nowUtc
    ) {
        PaperPortfolioRiskWatermarkEntity wm = watermarkRepository.findForUpdate(portfolio.getId(), currency)
            .orElseGet(() -> {
                PaperPortfolioRiskWatermarkEntity created = new PaperPortfolioRiskWatermarkEntity();
                created.setPortfolio(portfolio);
                created.setCurrency(currency);
                created.setPeakEquity(BigDecimal.ZERO.setScale(8, RoundingMode.UNNECESSARY));
                created.setMaxDrawdownPct(BigDecimal.ZERO.setScale(4, RoundingMode.UNNECESSARY));
                created.setUpdatedAtUtc(nowUtc);
                return created;
            });

        BigDecimal hundred = new BigDecimal("100");
        boolean outOfOrder = wm.getLastSnapshotAtUtc() != null
            && (newSnap.getCapturedAtUtc().isBefore(wm.getLastSnapshotAtUtc())
                || (newSnap.getCapturedAtUtc().equals(wm.getLastSnapshotAtUtc())
                    && wm.getLastSnapshotId() != null
                    && newSnap.getId() <= wm.getLastSnapshotId()));

        if (outOfOrder || wm.getLastSnapshotAtUtc() == null) {
            BigDecimal peak = BigDecimal.ZERO.setScale(8, RoundingMode.UNNECESSARY);
            BigDecimal maxDd = BigDecimal.ZERO.setScale(4, RoundingMode.UNNECESSARY);
            Instant lastTs = null;
            Long lastId = null;
            org.springframework.data.domain.Slice<PaperPortfolioSnapshotEntity> slice =
                snapshotRepository.findByPortfolio_IdOrderByCapturedAtUtcAscIdAsc(
                    portfolio.getId(), PageRequest.of(0, PaperTradingSupport.STREAM_BATCH)
                );
            while (true) {
                for (PaperPortfolioSnapshotEntity s : slice.getContent()) {
                    if (!s.getReportingCurrency().equalsIgnoreCase(currency)) {
                        continue;
                    }
                    BigDecimal eq = s.getVirtualEquity();
                    if (eq.compareTo(peak) > 0) {
                        peak = eq;
                    }
                    if (peak.compareTo(BigDecimal.ZERO) > 0 && eq.compareTo(peak) < 0) {
                        BigDecimal dd = peak.subtract(eq).multiply(hundred).divide(peak, 4, RoundingMode.HALF_UP);
                        if (dd.compareTo(maxDd) > 0) {
                            maxDd = dd;
                        }
                    }
                    lastTs = s.getCapturedAtUtc();
                    lastId = s.getId();
                }
                if (!slice.hasNext() || lastTs == null || lastId == null) {
                    break;
                }
                slice = snapshotRepository.findSliceAfterCursor(
                    portfolio.getId(), lastTs, lastId, PageRequest.of(0, PaperTradingSupport.STREAM_BATCH)
                );
            }
            wm.setPeakEquity(peak.max(wm.getPeakEquity()));
            wm.setMaxDrawdownPct(maxDd.max(wm.getMaxDrawdownPct()));
            wm.setLastSnapshotAtUtc(lastTs);
            wm.setLastSnapshotId(lastId);
        } else {
            BigDecimal eq = newSnap.getVirtualEquity();
            if (eq.compareTo(wm.getPeakEquity()) > 0) {
                wm.setPeakEquity(eq.setScale(8, RoundingMode.HALF_UP));
            }
            if (wm.getPeakEquity().compareTo(BigDecimal.ZERO) > 0 && eq.compareTo(wm.getPeakEquity()) < 0) {
                BigDecimal dd = wm.getPeakEquity().subtract(eq)
                    .multiply(hundred).divide(wm.getPeakEquity(), 4, RoundingMode.HALF_UP);
                if (dd.compareTo(wm.getMaxDrawdownPct()) > 0) {
                    wm.setMaxDrawdownPct(dd);
                }
            }
            wm.setLastSnapshotAtUtc(newSnap.getCapturedAtUtc());
            wm.setLastSnapshotId(newSnap.getId());
        }
        wm.setUpdatedAtUtc(nowUtc);
        watermarkRepository.saveAndFlush(wm);
    }
}
