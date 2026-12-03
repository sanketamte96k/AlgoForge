package com.algoforge.service.risk;

import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.exception.DuplicateResourceException;
import com.algoforge.common.exception.ResourceNotFoundException;
import com.algoforge.common.exception.UnauthorizedOperationException;
import com.algoforge.common.mapping.MappingSupport;
import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.entity.ConfigurationChangeLogEntity;
import com.algoforge.entity.EmergencyStopEventEntity;
import com.algoforge.entity.InstrumentEntity;
import com.algoforge.entity.InstrumentRiskLimitEntity;
import com.algoforge.entity.PortfolioEntity;
import com.algoforge.entity.PortfolioRiskLimitEntity;
import com.algoforge.entity.RiskConfigurationEntity;
import com.algoforge.entity.RiskProfileEntity;
import com.algoforge.entity.StrategyRiskLimitEntity;
import com.algoforge.entity.StrategyVersionEntity;
import com.algoforge.entity.UserEntity;
import com.algoforge.enums.AuditActorType;
import com.algoforge.enums.ConfigChangeDomain;
import com.algoforge.enums.EmergencyStopScope;
import com.algoforge.enums.EmergencyStopTriggerSource;
import com.algoforge.enums.SecurityEventOutcome;
import com.algoforge.enums.SecurityEventSeverity;
import com.algoforge.enums.TradingMode;
import com.algoforge.repository.ConfigurationChangeLogRepository;
import com.algoforge.repository.EmergencyStopEventRepository;
import com.algoforge.repository.InstrumentRepository;
import com.algoforge.repository.InstrumentRiskLimitRepository;
import com.algoforge.repository.PortfolioRepository;
import com.algoforge.repository.PortfolioRiskLimitRepository;
import com.algoforge.repository.RiskConfigurationRepository;
import com.algoforge.repository.RiskProfileRepository;
import com.algoforge.repository.StrategyRiskLimitRepository;
import com.algoforge.repository.StrategyVersionRepository;
import com.algoforge.repository.UserRepository;
import com.algoforge.service.audit.SecurityAuditService;
import com.algoforge.service.risk.dto.RiskDtos.InitializePaperRiskProfileRequest;
import com.algoforge.service.risk.dto.RiskDtos.InstrumentRiskLimitResponse;
import com.algoforge.service.risk.dto.RiskDtos.PortfolioRiskLimitResponse;
import com.algoforge.service.risk.dto.RiskDtos.RiskConfigurationResponse;
import com.algoforge.service.risk.dto.RiskDtos.StrategyRiskLimitResponse;
import com.algoforge.service.risk.dto.RiskDtos.UpdateRiskConfigurationRequest;
import com.algoforge.service.risk.dto.RiskDtos.UpsertInstrumentRiskLimitRequest;
import com.algoforge.service.risk.dto.RiskDtos.UpsertPortfolioRiskLimitRequest;
import com.algoforge.service.risk.dto.RiskDtos.UpsertStrategyRiskLimitRequest;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/**
 * Versioned risk configuration, portfolio/strategy/instrument limit management, and governance
 * enforcement preventing threshold relaxation while emergency risk locks remain active.
 */
@Service
public class RiskConfigurationService {

    private final UserRepository userRepository;
    private final RiskProfileRepository riskProfileRepository;
    private final RiskConfigurationRepository riskConfigurationRepository;
    private final PortfolioRepository portfolioRepository;
    private final StrategyVersionRepository strategyVersionRepository;
    private final InstrumentRepository instrumentRepository;
    private final PortfolioRiskLimitRepository portfolioRiskLimitRepository;
    private final StrategyRiskLimitRepository strategyRiskLimitRepository;
    private final InstrumentRiskLimitRepository instrumentRiskLimitRepository;
    private final EmergencyStopEventRepository emergencyStopRepository;
    private final ConfigurationChangeLogRepository configChangeLogRepository;
    private final SecurityAuditService securityAuditService;
    private final ObjectMapper objectMapper;
    private final Clock utcClock;

    public RiskConfigurationService(
        UserRepository userRepository,
        RiskProfileRepository riskProfileRepository,
        RiskConfigurationRepository riskConfigurationRepository,
        PortfolioRepository portfolioRepository,
        StrategyVersionRepository strategyVersionRepository,
        InstrumentRepository instrumentRepository,
        PortfolioRiskLimitRepository portfolioRiskLimitRepository,
        StrategyRiskLimitRepository strategyRiskLimitRepository,
        InstrumentRiskLimitRepository instrumentRiskLimitRepository,
        EmergencyStopEventRepository emergencyStopRepository,
        ConfigurationChangeLogRepository configChangeLogRepository,
        SecurityAuditService securityAuditService,
        ObjectMapper objectMapper,
        Clock utcClock
    ) {
        this.userRepository = userRepository;
        this.riskProfileRepository = riskProfileRepository;
        this.riskConfigurationRepository = riskConfigurationRepository;
        this.portfolioRepository = portfolioRepository;
        this.strategyVersionRepository = strategyVersionRepository;
        this.instrumentRepository = instrumentRepository;
        this.portfolioRiskLimitRepository = portfolioRiskLimitRepository;
        this.strategyRiskLimitRepository = strategyRiskLimitRepository;
        this.instrumentRiskLimitRepository = instrumentRiskLimitRepository;
        this.emergencyStopRepository = emergencyStopRepository;
        this.configChangeLogRepository = configChangeLogRepository;
        this.securityAuditService = securityAuditService;
        this.objectMapper = objectMapper;
        this.utcClock = utcClock;
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('RISK_READ')")
    public RiskConfigurationResponse getActiveConfigurationForUser(
        Long targetUserId,
        TradingMode mode,
        String profileCode,
        Long actorUserId,
        boolean canAuditRead
    ) {
        if (!canAuditRead && !targetUserId.equals(actorUserId)) {
            throw new UnauthorizedOperationException("RISK_ACCESS_DENIED", "Cannot read another user's risk configuration.");
        }
        RiskProfileEntity profile = resolveProfile(targetUserId, mode, profileCode);
        RiskConfigurationEntity cfg = riskConfigurationRepository
            .findTop1ByRiskProfile_IdAndIsActiveTrueOrderByConfigVersionDesc(profile.getId())
            .orElseThrow(() -> new ResourceNotFoundException("Active risk configuration was not found."));
        return toResponse(profile, cfg);
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('RISK_READ')")
    public RiskConfigurationResponse getConfigurationByUuid(UUID configUuid, Long actorUserId, boolean canAuditRead) {
        RiskConfigurationEntity cfg = riskConfigurationRepository.findByExternalUuid(configUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Risk configuration was not found."));
        RiskProfileEntity profile = cfg.getRiskProfile();
        if (!canAuditRead && !profile.getUser().getId().equals(actorUserId)) {
            throw new UnauthorizedOperationException("RISK_ACCESS_DENIED", "Cannot read another user's risk configuration.");
        }
        return toResponse(profile, cfg);
    }

    @Transactional
    @PreAuthorize("hasAuthority('RISK_EDIT')")
    public RiskConfigurationResponse initializePaperSimulationDefaults(
        Long targetUserId,
        InitializePaperRiskProfileRequest request,
        Long actorUserId,
        String sourceIp,
        String correlationId
    ) {
        Instant nowUtc = utcClock.instant();
        String corrId = RiskCalculationSupport.resolveCorrelationId(correlationId);
        UserEntity targetUser = userRepository.findById(targetUserId)
            .orElseThrow(() -> new ResourceNotFoundException("Target user was not found."));
        UserEntity actor = userRepository.findById(actorUserId)
            .orElseThrow(() -> new UnauthorizedOperationException("Actor account not found."));

        String code = (request.profileCode() == null || request.profileCode().isBlank())
            ? "PAPER_SIM_DEFAULT"
            : request.profileCode().trim().toUpperCase();
        String name = (request.profileName() == null || request.profileName().isBlank())
            ? "Paper Simulation Default Policy"
            : request.profileName().trim();

        if (riskProfileRepository.findByUser_IdAndProfileCodeAndTradingMode(
            targetUser.getId(), code, TradingMode.PAPER).isPresent()) {
            throw new DuplicateResourceException(
                "DUPLICATE_RISK_PROFILE",
                "Risk profile '" + code + "' already exists; never silently overwrites existing configuration."
            );
        }

        RiskProfileEntity profile = new RiskProfileEntity();
        profile.setExternalUuid(UuidV7Generator.generate());
        profile.setUser(targetUser);
        profile.setProfileCode(code);
        profile.setProfileName(name);
        profile.setTradingMode(TradingMode.PAPER);
        profile.setIsDefault(riskProfileRepository.findByUser_IdAndTradingMode(targetUser.getId(), TradingMode.PAPER).isEmpty());
        profile = riskProfileRepository.saveAndFlush(profile);

        RiskConfigurationEntity cfg = new RiskConfigurationEntity();
        cfg.setExternalUuid(UuidV7Generator.generate());
        cfg.setRiskProfile(profile);
        cfg.setUpdatedByUser(actor);
        cfg.setConfigVersion(1);
        cfg.setIsActive(Boolean.TRUE);
        cfg.setTradingDayTimezone("Asia/Kolkata");
        cfg.setDailyCutoffLocalTime(LocalTime.MIDNIGHT);
        cfg.setRiskPerTradePct(DefaultSimulationRiskPolicy.RISK_PER_TRADE_PCT);
        cfg.setMaxLeverage(DefaultSimulationRiskPolicy.DEFAULT_PAPER_MAX_LEVERAGE);
        cfg.setDynamicLeverageEnabled(Boolean.TRUE);
        cfg.setDailyLossLimitPct(DefaultSimulationRiskPolicy.DAILY_LOSS_LIMIT_PCT);
        cfg.setEmergencyLossLimitPct(DefaultSimulationRiskPolicy.EMERGENCY_LOSS_LIMIT_PCT);
        cfg.setMaxPortfolioDrawdownPct(DefaultSimulationRiskPolicy.MAX_PORTFOLIO_DRAWDOWN_PCT);
        cfg.setMaxMarginUtilizationPct(DefaultSimulationRiskPolicy.MAX_MARGIN_UTILIZATION_PCT);
        cfg.setMinLiquidationBufferPct(DefaultSimulationRiskPolicy.DEFAULT_MIN_LIQUIDATION_BUFFER_PCT);
        cfg.setCorrelationThreshold(DefaultSimulationRiskPolicy.DEFAULT_CORRELATION_THRESHOLD);
        cfg.setMaxCorrelatedExposurePct(DefaultSimulationRiskPolicy.DEFAULT_MAX_CORRELATED_EXPOSURE_PCT);
        cfg = riskConfigurationRepository.saveAndFlush(cfg);

        recordConfigChange(
            actor, "risk_configurations", cfg.getId(), null, serializeConfig(cfg),
            request.reason().trim(), false, nowUtc
        );
        securityAuditService.recordSecurityAndAudit(
            actor, AuditActorType.USER, null,
            "RISK_CONFIGURATION_INITIALIZED", SecurityEventSeverity.INFO, SecurityEventOutcome.SUCCESS,
            "RISK_CONFIGURATION", cfg.getExternalUuid().toString(),
            "Initialized paper simulation default risk configuration v1",
            null, serializeConfig(cfg), sourceIp, corrId
        );
        return toResponse(profile, cfg);
    }

    @Transactional
    @PreAuthorize("hasAuthority('RISK_EDIT')")
    public RiskConfigurationResponse createConfigurationVersion(
        UpdateRiskConfigurationRequest request,
        Long actorUserId,
        String sourceIp,
        String correlationId
    ) {
        Instant nowUtc = utcClock.instant();
        String corrId = RiskCalculationSupport.resolveCorrelationId(correlationId);
        UUID profileUuid = MappingSupport.parseUuid(request.riskProfileUuid(), "riskProfileUuid");
        UserEntity actor = userRepository.findById(actorUserId)
            .orElseThrow(() -> new UnauthorizedOperationException("Actor account not found."));
        RiskProfileEntity profile = riskProfileRepository.findByExternalUuid(profileUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Risk profile was not found."));

        // Block risk configuration modification while any active emergency lock affects this user/scope
        enforceNoActiveEmergencyLockForUserScope(profile.getUser().getId(), profile.getTradingMode());

        BigDecimal riskPerTrade = MappingSupport.requireScaleAtMost(request.riskPerTradePct(), 4, "riskPerTradePct");
        BigDecimal maxLev = MappingSupport.requireScaleAtMost(request.maxLeverage(), 4, "maxLeverage");
        BigDecimal dailyLoss = MappingSupport.requireScaleAtMost(request.dailyLossLimitPct(), 4, "dailyLossLimitPct");
        BigDecimal emgLoss = MappingSupport.requireScaleAtMost(request.emergencyLossLimitPct(), 4, "emergencyLossLimitPct");
        BigDecimal maxDd = MappingSupport.requireScaleAtMost(request.maxPortfolioDrawdownPct(), 4, "maxPortfolioDrawdownPct");
        BigDecimal maxMargin = MappingSupport.requireScaleAtMost(request.maxMarginUtilizationPct(), 4, "maxMarginUtilizationPct");
        BigDecimal minLiq = MappingSupport.requireScaleAtMost(request.minLiquidationBufferPct(), 4, "minLiquidationBufferPct");
        BigDecimal corrThresh = request.correlationThreshold() == null
            ? DefaultSimulationRiskPolicy.DEFAULT_CORRELATION_THRESHOLD
            : MappingSupport.requireScaleAtMost(request.correlationThreshold(), 4, "correlationThreshold");
        BigDecimal maxCorrExp = MappingSupport.requireScaleAtMost(request.maxCorrelatedExposurePct(), 4, "maxCorrelatedExposurePct");

        if (emgLoss.compareTo(dailyLoss) < 0) {
            throw new BusinessRuleViolationException(
                "INVALID_RISK_THRESHOLD_ORDER",
                "emergencyLossLimitPct must be >= dailyLossLimitPct."
            );
        }

        RiskConfigurationEntity previousActive = riskConfigurationRepository
            .findTop1ByRiskProfile_IdAndIsActiveTrueOrderByConfigVersionDesc(profile.getId())
            .orElse(null);

        if (previousActive != null) {
            boolean relaxesProtection = riskPerTrade.compareTo(previousActive.getRiskPerTradePct()) > 0
                || dailyLoss.compareTo(previousActive.getDailyLossLimitPct()) > 0
                || emgLoss.compareTo(previousActive.getEmergencyLossLimitPct()) > 0
                || maxDd.compareTo(previousActive.getMaxPortfolioDrawdownPct()) > 0
                || maxMargin.compareTo(previousActive.getMaxMarginUtilizationPct()) > 0
                || maxLev.compareTo(previousActive.getMaxLeverage()) > 0;
            if (relaxesProtection && !Boolean.TRUE.equals(request.confirmSensitiveChange())) {
                throw new BusinessRuleViolationException(
                    "SENSITIVE_RISK_RELAXATION_CONFIRMATION_REQUIRED",
                    "Relaxing risk protection limits requires confirmSensitiveChange=true."
                );
            }
            previousActive.setIsActive(Boolean.FALSE);
            riskConfigurationRepository.saveAndFlush(previousActive);
        }

        int nextVersion = riskConfigurationRepository
            .findTop1ByRiskProfile_IdOrderByConfigVersionDesc(profile.getId())
            .map(c -> c.getConfigVersion() + 1)
            .orElse(1);

        RiskConfigurationEntity next = new RiskConfigurationEntity();
        next.setExternalUuid(UuidV7Generator.generate());
        next.setRiskProfile(profile);
        next.setUpdatedByUser(actor);
        next.setConfigVersion(nextVersion);
        next.setIsActive(Boolean.TRUE);
        next.setTradingDayTimezone("Asia/Kolkata");
        next.setDailyCutoffLocalTime(LocalTime.MIDNIGHT);
        next.setRiskPerTradePct(riskPerTrade);
        next.setMaxLeverage(maxLev);
        next.setDynamicLeverageEnabled(request.dynamicLeverageEnabled() == null || Boolean.TRUE.equals(request.dynamicLeverageEnabled()));
        next.setDailyLossLimitPct(dailyLoss);
        next.setEmergencyLossLimitPct(emgLoss);
        next.setMaxPortfolioDrawdownPct(maxDd);
        next.setMaxMarginUtilizationPct(maxMargin);
        next.setMinLiquidationBufferPct(minLiq);
        next.setCorrelationThreshold(corrThresh);
        next.setMaxCorrelatedExposurePct(maxCorrExp);
        RiskConfigurationEntity saved = riskConfigurationRepository.saveAndFlush(next);

        Map<String, Object> beforeMap = previousActive == null ? null : serializeConfig(previousActive);
        Map<String, Object> afterMap = serializeConfig(saved);
        recordConfigChange(
            actor, "risk_configurations", saved.getId(), beforeMap, afterMap,
            request.changeReason().trim(), Boolean.TRUE.equals(request.twoFactorVerified()), nowUtc
        );
        securityAuditService.recordSecurityAndAudit(
            actor, AuditActorType.USER, null,
            "RISK_CONFIGURATION_UPDATED", SecurityEventSeverity.WARNING, SecurityEventOutcome.SUCCESS,
            "RISK_CONFIGURATION", saved.getExternalUuid().toString(),
            "Created risk configuration version v" + saved.getConfigVersion() + ": " + request.changeReason().trim(),
            beforeMap, afterMap, sourceIp, corrId
        );
        return toResponse(profile, saved);
    }

    @Transactional
    @PreAuthorize("hasAuthority('RISK_EDIT')")
    public PortfolioRiskLimitResponse upsertPortfolioRiskLimit(
        UUID portfolioUuid,
        UpsertPortfolioRiskLimitRequest request,
        Long actorUserId,
        String sourceIp,
        String correlationId
    ) {
        Instant nowUtc = utcClock.instant();
        UserEntity actor = userRepository.findById(actorUserId)
            .orElseThrow(() -> new UnauthorizedOperationException("Actor account not found."));
        PortfolioEntity portfolio = portfolioRepository.findByExternalUuidForUpdate(portfolioUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Portfolio was not found."));
        UUID cfgUuid = MappingSupport.parseUuid(request.riskConfigurationUuid(), "riskConfigurationUuid");
        RiskConfigurationEntity cfg = riskConfigurationRepository.findByExternalUuid(cfgUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Risk configuration was not found."));

        BigDecimal maxGross = MappingSupport.requireScaleAtMost(request.maxGrossNotionalPct(), 4, "maxGrossNotionalPct");
        BigDecimal maxNet = MappingSupport.requireScaleAtMost(request.maxNetExposurePct(), 4, "maxNetExposurePct");

        PortfolioRiskLimitEntity entity = portfolioRiskLimitRepository
            .findByRiskConfiguration_IdAndPortfolio_Id(cfg.getId(), portfolio.getId())
            .orElseGet(() -> {
                PortfolioRiskLimitEntity created = new PortfolioRiskLimitEntity();
                created.setRiskConfiguration(cfg);
                created.setPortfolio(portfolio);
                return created;
            });
        Map<String, Object> beforeMap = entity.getId() == null ? null : Map.of(
            "maxConcurrentPositions", entity.getMaxConcurrentPositions(),
            "maxGrossNotionalPct", entity.getMaxGrossNotionalPct().toPlainString(),
            "maxNetExposurePct", entity.getMaxNetExposurePct().toPlainString()
        );
        entity.setMaxConcurrentPositions(request.maxConcurrentPositions());
        entity.setMaxGrossNotionalPct(maxGross);
        entity.setMaxNetExposurePct(maxNet);
        entity.setAutoFlattenOnEmergency(Boolean.TRUE.equals(request.autoFlattenOnEmergency()));
        PortfolioRiskLimitEntity saved = portfolioRiskLimitRepository.saveAndFlush(entity);

        Map<String, Object> afterMap = Map.of(
            "maxConcurrentPositions", saved.getMaxConcurrentPositions(),
            "maxGrossNotionalPct", saved.getMaxGrossNotionalPct().toPlainString(),
            "maxNetExposurePct", saved.getMaxNetExposurePct().toPlainString(),
            "autoFlattenOnEmergency", Boolean.TRUE.equals(saved.getAutoFlattenOnEmergency())
        );
        recordConfigChange(
            actor, "portfolio_risk_limits", saved.getId(), beforeMap, afterMap,
            request.changeReason().trim(), false, nowUtc
        );
        securityAuditService.recordSecurityAndAudit(
            actor, AuditActorType.USER, null,
            "PORTFOLIO_RISK_LIMIT_UPDATED", SecurityEventSeverity.INFO, SecurityEventOutcome.SUCCESS,
            "PORTFOLIO_RISK_LIMIT", portfolio.getExternalUuid().toString(),
            "Updated portfolio risk limits: " + request.changeReason().trim(),
            beforeMap, afterMap, sourceIp, RiskCalculationSupport.resolveCorrelationId(correlationId)
        );

        return new PortfolioRiskLimitResponse(
            portfolio.getExternalUuid().toString(),
            cfg.getExternalUuid().toString(),
            saved.getMaxConcurrentPositions(),
            saved.getMaxGrossNotionalPct(),
            saved.getMaxNetExposurePct(),
            Boolean.TRUE.equals(saved.getAutoFlattenOnEmergency()),
            MappingSupport.preserveUtc(saved.getUpdatedAtUtc())
        );
    }

    @Transactional
    @PreAuthorize("hasAuthority('RISK_EDIT')")
    public StrategyRiskLimitResponse upsertStrategyRiskLimit(
        UUID strategyVersionUuid,
        UpsertStrategyRiskLimitRequest request,
        Long actorUserId,
        String sourceIp,
        String correlationId
    ) {
        Instant nowUtc = utcClock.instant();
        UserEntity actor = userRepository.findById(actorUserId)
            .orElseThrow(() -> new UnauthorizedOperationException("Actor account not found."));
        StrategyVersionEntity strategyVersion = strategyVersionRepository.findByExternalUuid(strategyVersionUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Strategy version was not found."));
        UUID cfgUuid = MappingSupport.parseUuid(request.riskConfigurationUuid(), "riskConfigurationUuid");
        RiskConfigurationEntity cfg = riskConfigurationRepository.findByExternalUuid(cfgUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Risk configuration was not found."));

        BigDecimal maxAlloc = MappingSupport.requireScaleAtMost(request.maxStrategyAllocationPct(), 4, "maxStrategyAllocationPct");
        BigDecimal maxLev = MappingSupport.requireScaleAtMost(request.maxStrategyLeverage(), 4, "maxStrategyLeverage");

        StrategyRiskLimitEntity entity = strategyRiskLimitRepository
            .findByRiskConfiguration_IdAndStrategyVersion_Id(cfg.getId(), strategyVersion.getId())
            .orElseGet(() -> {
                StrategyRiskLimitEntity created = new StrategyRiskLimitEntity();
                created.setRiskConfiguration(cfg);
                created.setStrategyVersion(strategyVersion);
                return created;
            });
        Map<String, Object> beforeMap = entity.getId() == null ? null : Map.of(
            "maxStrategyAllocationPct", entity.getMaxStrategyAllocationPct().toPlainString(),
            "maxStrategyLeverage", entity.getMaxStrategyLeverage().toPlainString(),
            "maxOpenTrades", entity.getMaxOpenTrades(),
            "duplicateCooldownSeconds", entity.getDuplicateCooldownSeconds()
        );
        entity.setMaxStrategyAllocationPct(maxAlloc);
        entity.setMaxStrategyLeverage(maxLev);
        entity.setMaxOpenTrades(request.maxOpenTrades());
        entity.setDuplicateCooldownSeconds(request.duplicateCooldownSeconds());
        StrategyRiskLimitEntity saved = strategyRiskLimitRepository.saveAndFlush(entity);

        Map<String, Object> afterMap = Map.of(
            "maxStrategyAllocationPct", saved.getMaxStrategyAllocationPct().toPlainString(),
            "maxStrategyLeverage", saved.getMaxStrategyLeverage().toPlainString(),
            "maxOpenTrades", saved.getMaxOpenTrades(),
            "duplicateCooldownSeconds", saved.getDuplicateCooldownSeconds()
        );
        recordConfigChange(
            actor, "strategy_risk_limits", saved.getId(), beforeMap, afterMap,
            request.changeReason().trim(), false, nowUtc
        );
        securityAuditService.recordSecurityAndAudit(
            actor, AuditActorType.USER, null,
            "STRATEGY_RISK_LIMIT_UPDATED", SecurityEventSeverity.INFO, SecurityEventOutcome.SUCCESS,
            "STRATEGY_RISK_LIMIT", strategyVersion.getExternalUuid().toString(),
            "Updated strategy risk limits: " + request.changeReason().trim(),
            beforeMap, afterMap, sourceIp, RiskCalculationSupport.resolveCorrelationId(correlationId)
        );

        return new StrategyRiskLimitResponse(
            strategyVersion.getExternalUuid().toString(),
            cfg.getExternalUuid().toString(),
            saved.getMaxStrategyAllocationPct(),
            saved.getMaxStrategyLeverage(),
            saved.getMaxOpenTrades(),
            saved.getDuplicateCooldownSeconds(),
            MappingSupport.preserveUtc(saved.getUpdatedAtUtc())
        );
    }

    @Transactional
    @PreAuthorize("hasAuthority('RISK_EDIT')")
    public InstrumentRiskLimitResponse upsertInstrumentRiskLimit(
        UUID instrumentUuid,
        UpsertInstrumentRiskLimitRequest request,
        Long actorUserId,
        String sourceIp,
        String correlationId
    ) {
        Instant nowUtc = utcClock.instant();
        UserEntity actor = userRepository.findById(actorUserId)
            .orElseThrow(() -> new UnauthorizedOperationException("Actor account not found."));
        InstrumentEntity instrument = instrumentRepository.findByExternalUuid(instrumentUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Instrument was not found."));
        UUID cfgUuid = MappingSupport.parseUuid(request.riskConfigurationUuid(), "riskConfigurationUuid");
        RiskConfigurationEntity cfg = riskConfigurationRepository.findByExternalUuid(cfgUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Risk configuration was not found."));

        BigDecimal maxExp = MappingSupport.requireScaleAtMost(request.maxInstrumentExposurePct(), 4, "maxInstrumentExposurePct");
        BigDecimal maxLev = MappingSupport.requireScaleAtMost(request.maxInstrumentLeverage(), 4, "maxInstrumentLeverage");
        BigDecimal maxSlip = MappingSupport.requireScaleAtMost(request.maxAllowedSlippageBps(), 6, "maxAllowedSlippageBps");

        InstrumentRiskLimitEntity entity = instrumentRiskLimitRepository
            .findByRiskConfiguration_IdAndInstrument_Id(cfg.getId(), instrument.getId())
            .orElseGet(() -> {
                InstrumentRiskLimitEntity created = new InstrumentRiskLimitEntity();
                created.setRiskConfiguration(cfg);
                created.setInstrument(instrument);
                return created;
            });
        Map<String, Object> beforeMap = entity.getId() == null ? null : Map.of(
            "maxInstrumentExposurePct", entity.getMaxInstrumentExposurePct().toPlainString(),
            "maxInstrumentLeverage", entity.getMaxInstrumentLeverage().toPlainString(),
            "maxAllowedSlippageBps", entity.getMaxAllowedSlippageBps().toPlainString()
        );
        entity.setMaxInstrumentExposurePct(maxExp);
        entity.setMaxInstrumentLeverage(maxLev);
        entity.setMaxAllowedSlippageBps(maxSlip);
        InstrumentRiskLimitEntity saved = instrumentRiskLimitRepository.saveAndFlush(entity);

        Map<String, Object> afterMap = Map.of(
            "maxInstrumentExposurePct", saved.getMaxInstrumentExposurePct().toPlainString(),
            "maxInstrumentLeverage", saved.getMaxInstrumentLeverage().toPlainString(),
            "maxAllowedSlippageBps", saved.getMaxAllowedSlippageBps().toPlainString()
        );
        recordConfigChange(
            actor, "instrument_risk_limits", saved.getId(), beforeMap, afterMap,
            request.changeReason().trim(), false, nowUtc
        );
        securityAuditService.recordSecurityAndAudit(
            actor, AuditActorType.USER, null,
            "INSTRUMENT_RISK_LIMIT_UPDATED", SecurityEventSeverity.INFO, SecurityEventOutcome.SUCCESS,
            "INSTRUMENT_RISK_LIMIT", instrument.getExternalUuid().toString(),
            "Updated instrument risk limits: " + request.changeReason().trim(),
            beforeMap, afterMap, sourceIp, RiskCalculationSupport.resolveCorrelationId(correlationId)
        );

        return new InstrumentRiskLimitResponse(
            instrument.getExternalUuid().toString(),
            instrument.getSymbol(),
            cfg.getExternalUuid().toString(),
            saved.getMaxInstrumentExposurePct(),
            saved.getMaxInstrumentLeverage(),
            saved.getMaxAllowedSlippageBps(),
            MappingSupport.preserveUtc(saved.getUpdatedAtUtc())
        );
    }

    private void enforceNoActiveEmergencyLockForUserScope(Long targetUserId, TradingMode mode) {
        List<EmergencyStopScope> scopes = mode == TradingMode.PAPER
            ? List.of(EmergencyStopScope.GLOBAL, EmergencyStopScope.PAPER_ONLY)
            : List.of(EmergencyStopScope.GLOBAL, EmergencyStopScope.LIVE_ONLY);
        Slice<EmergencyStopEventEntity> globalStops = emergencyStopRepository
            .findByIsActiveTrueAndScopeInOrderByTriggeredAtUtcDescIdDesc(scopes, PageRequest.of(0, 20));
        for (EmergencyStopEventEntity stop : globalStops.getContent()) {
            if (stop.getTriggerSource() != EmergencyStopTriggerSource.DAILY_LOSS_AUTO) {
                throw new BusinessRuleViolationException(
                    "EMERGENCY_LOCK_ACTIVE_CONFIG_CHANGE_FORBIDDEN",
                    "Cannot modify risk configuration thresholds while an emergency stop lock is active."
                );
            }
        }
        List<PortfolioEntity> userPortfolios = portfolioRepository.findByUser_IdOrderByUpdatedAtUtcDescIdDesc(
            targetUserId, PageRequest.of(0, 50)
        ).getContent();
        for (PortfolioEntity p : userPortfolios) {
            boolean modeMatches = (mode == TradingMode.PAPER && p.getAccountScope().name().equals("PAPER"))
                || (mode == TradingMode.LIVE && p.getAccountScope().name().equals("LIVE"));
            if (!modeMatches) {
                continue;
            }
            Slice<EmergencyStopEventEntity> pStops = emergencyStopRepository
                .findByPortfolio_IdAndIsActiveTrueOrderByTriggeredAtUtcDescIdDesc(p.getId(), PageRequest.of(0, 20));
            for (EmergencyStopEventEntity stop : pStops.getContent()) {
                if (stop.getTriggerSource() != EmergencyStopTriggerSource.DAILY_LOSS_AUTO) {
                    throw new BusinessRuleViolationException(
                        "EMERGENCY_LOCK_ACTIVE_CONFIG_CHANGE_FORBIDDEN",
                        "Cannot modify risk configuration thresholds while an emergency stop lock is active on portfolio "
                            + p.getExternalUuid() + "."
                    );
                }
            }
        }
    }

    private RiskProfileEntity resolveProfile(Long targetUserId, TradingMode mode, String profileCode) {
        if (profileCode != null && !profileCode.isBlank()) {
            return riskProfileRepository.findByUser_IdAndProfileCodeAndTradingMode(targetUserId, profileCode.trim(), mode)
                .orElseThrow(() -> new ResourceNotFoundException("Risk profile was not found."));
        }
        List<RiskProfileEntity> profiles = riskProfileRepository.findByUser_IdAndTradingMode(targetUserId, mode);
        return profiles.stream()
            .filter(p -> Boolean.TRUE.equals(p.getIsDefault()))
            .findFirst()
            .or(() -> profiles.stream().findFirst())
            .orElseThrow(() -> new ResourceNotFoundException("No risk profile configured for mode " + mode + "."));
    }

    private void recordConfigChange(
        UserEntity actor,
        String targetTable,
        Long targetRecordId,
        Map<String, Object> beforeMap,
        Map<String, Object> afterMap,
        String reason,
        boolean twoFactorVerified,
        Instant nowUtc
    ) {
        ConfigurationChangeLogEntity log = new ConfigurationChangeLogEntity();
        log.setExternalUuid(UuidV7Generator.generate());
        log.setChangedByUser(actor);
        log.setConfigDomain(ConfigChangeDomain.RISK);
        log.setTargetTable(targetTable);
        log.setTargetRecordId(targetRecordId);
        log.setChangeReason(RiskCalculationSupport.truncate(reason, 255));
        log.setTwoFactorVerified(twoFactorVerified);
        log.setChangedAtUtc(nowUtc);
        try {
            log.setPreviousJson(beforeMap == null ? null : objectMapper.writeValueAsString(beforeMap));
            log.setNewJson(objectMapper.writeValueAsString(afterMap));
        } catch (JacksonException ex) {
            throw new IllegalStateException("Failed to serialize configuration change log.", ex);
        }
        configChangeLogRepository.saveAndFlush(log);
    }

    private Map<String, Object> serializeConfig(RiskConfigurationEntity cfg) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("configVersion", cfg.getConfigVersion());
        map.put("riskPerTradePct", cfg.getRiskPerTradePct().toPlainString());
        map.put("maxLeverage", cfg.getMaxLeverage().toPlainString());
        map.put("dailyLossLimitPct", cfg.getDailyLossLimitPct().toPlainString());
        map.put("emergencyLossLimitPct", cfg.getEmergencyLossLimitPct().toPlainString());
        map.put("maxPortfolioDrawdownPct", cfg.getMaxPortfolioDrawdownPct().toPlainString());
        map.put("maxMarginUtilizationPct", cfg.getMaxMarginUtilizationPct().toPlainString());
        map.put("minLiquidationBufferPct", cfg.getMinLiquidationBufferPct().toPlainString());
        map.put("correlationThreshold", cfg.getCorrelationThreshold().toPlainString());
        map.put("maxCorrelatedExposurePct", cfg.getMaxCorrelatedExposurePct().toPlainString());
        return map;
    }

    private RiskConfigurationResponse toResponse(RiskProfileEntity profile, RiskConfigurationEntity cfg) {
        return new RiskConfigurationResponse(
            cfg.getExternalUuid().toString(),
            profile.getExternalUuid().toString(),
            profile.getProfileCode(),
            profile.getProfileName(),
            profile.getUser().getExternalUuid().toString(),
            profile.getUser().getUsername(),
            profile.getTradingMode(),
            cfg.getConfigVersion(),
            Boolean.TRUE.equals(cfg.getIsActive()),
            cfg.getTradingDayTimezone(),
            cfg.getDailyCutoffLocalTime().toString(),
            cfg.getRiskPerTradePct(),
            cfg.getMaxLeverage(),
            Boolean.TRUE.equals(cfg.getDynamicLeverageEnabled()),
            cfg.getDailyLossLimitPct(),
            cfg.getEmergencyLossLimitPct(),
            cfg.getMaxPortfolioDrawdownPct(),
            cfg.getMaxMarginUtilizationPct(),
            cfg.getMinLiquidationBufferPct(),
            cfg.getCorrelationThreshold(),
            cfg.getMaxCorrelatedExposurePct(),
            DefaultSimulationRiskPolicy.detectDiscrepancies(cfg),
            MappingSupport.preserveUtc(cfg.getCreatedAtUtc()),
            MappingSupport.preserveUtc(cfg.getUpdatedAtUtc())
        );
    }
}
