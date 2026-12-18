package com.algoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.exception.ResourceNotFoundException;
import com.algoforge.common.exception.UnauthorizedOperationException;
import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.entity.EmergencyStopEventEntity;
import com.algoforge.entity.ExchangeContractSpecEntity;
import com.algoforge.entity.ExchangeEntity;
import com.algoforge.entity.InstrumentEntity;
import com.algoforge.entity.PaperEmergencyCloseExecutionEntity;
import com.algoforge.entity.PaperOrderEntity;
import com.algoforge.entity.PaperPositionEntity;
import com.algoforge.entity.PaperReconciliationRunEntity;
import com.algoforge.entity.PaperTradingSessionEntity;
import com.algoforge.entity.PortfolioBalanceEntity;
import com.algoforge.entity.PortfolioEntity;
import com.algoforge.entity.RiskConfigurationEntity;
import com.algoforge.entity.RoleEntity;
import com.algoforge.entity.StrategyEntity;
import com.algoforge.entity.StrategyVersionEntity;
import com.algoforge.entity.UserEntity;
import com.algoforge.entity.UserRoleEntity;
import com.algoforge.entity.UserRoleId;
import com.algoforge.enums.AccountScope;
import com.algoforge.enums.AccountStatus;
import com.algoforge.enums.AssetClass;
import com.algoforge.enums.ContractType;
import com.algoforge.enums.EmergencyStopScope;
import com.algoforge.enums.EmergencyStopTriggerSource;
import com.algoforge.enums.FeeRole;
import com.algoforge.enums.OperationalAlertSeverity;
import com.algoforge.enums.OrderIntent;
import com.algoforge.enums.OrderStatus;
import com.algoforge.enums.OrderType;
import com.algoforge.enums.PaperEmergencyCloseStatus;
import com.algoforge.enums.PaperReconciliationStatus;
import com.algoforge.enums.PaperReportType;
import com.algoforge.enums.PaperSessionStatus;
import com.algoforge.enums.PositionStatus;
import com.algoforge.enums.StrategyLifecycleState;
import com.algoforge.enums.TradeSide;
import com.algoforge.repository.AuditLogRepository;
import com.algoforge.repository.EmergencyStopEventRepository;
import com.algoforge.repository.ExchangeContractSpecRepository;
import com.algoforge.repository.ExchangeRepository;
import com.algoforge.repository.InstrumentRepository;
import com.algoforge.repository.PaperEmergencyCloseExecutionRepository;
import com.algoforge.repository.PaperMarketDataHealthRepository;
import com.algoforge.repository.PaperOperationEvidenceRepository;
import com.algoforge.repository.PaperOrderRepository;
import com.algoforge.repository.PaperPositionRepository;
import com.algoforge.repository.PaperReconciliationRunRepository;
import com.algoforge.repository.PaperTradingSessionRepository;
import com.algoforge.repository.PortfolioBalanceRepository;
import com.algoforge.repository.PortfolioRepository;
import com.algoforge.repository.PortfolioTransactionRepository;
import com.algoforge.repository.RiskConfigurationRepository;
import com.algoforge.repository.RoleRepository;
import com.algoforge.repository.ServiceHealthEventRepository;
import com.algoforge.repository.StrategyRepository;
import com.algoforge.repository.StrategyVersionRepository;
import com.algoforge.repository.UserRepository;
import com.algoforge.repository.UserRoleRepository;
import com.algoforge.service.execution.paper.PaperEvidenceCollectionService;
import com.algoforge.service.execution.paper.PaperMarketDataHealthService;
import com.algoforge.service.execution.paper.PaperOperationalNotificationService;
import com.algoforge.service.execution.paper.PaperOperationalReconciliationService;
import com.algoforge.service.execution.paper.PaperOperationalRiskService;
import com.algoforge.service.execution.paper.PaperTradingService;
import com.algoforge.service.execution.paper.dto.PaperOperationsDtos.PaperOperationalReconciliationRunResponse;
import com.algoforge.service.execution.paper.dto.PaperOperationsDtos.RecordMarketObservationRequest;
import com.algoforge.service.execution.paper.dto.PaperOperationsDtos.TriggerPaperEmergencyCloseRequest;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.SimulatedMarketObservationInput;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.SimulationCostAssumptionsInput;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.SubmitPaperEntryRequest;
import com.algoforge.service.identity.RbacConstants;
import com.algoforge.service.risk.EmergencyStopService;
import com.algoforge.service.risk.PortfolioRiskManager;
import com.algoforge.service.risk.dto.RiskDtos.EmergencyStopResponse;
import com.algoforge.service.risk.dto.RiskDtos.ResetEmergencyStopRequest;
import com.algoforge.service.risk.dto.RiskDtos.RiskEntryEvaluationRequest;
import jakarta.servlet.Filter;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.ObjectMapper;

/**
 * Phase 16.4.3.12 conditional-findings remediation integration tests on an isolated disposable
 * MySQL 8.0.46 (Flyway V1..V19) instance covering MEDIUM-1, MEDIUM-2, LOW-3, LOW-4, and LOW-1.
 */
@SpringBootTest(classes = AlgoForgeApplication.class, webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class Phase16_4_3_12RemediationIntegrationTest {

    private static final String DISPOSABLE_DB = "algoforge_disposable_remediation_164312";

    private static Path tempRoot;
    private static int ephemeralPort;
    private static Process mysqldProcess;
    private static TimeZone previousDefaultTimeZone;
    private static String disposableRuntimePassword;
    private static String disposableMigratorPassword;
    private static String ephemeralJwtSecret;

    @Autowired private WebApplicationContext webApplicationContext;
    @Autowired @Qualifier("springSecurityFilterChain") private Filter springSecurityFilterChain;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private PlatformTransactionManager transactionManager;

    @Autowired private UserRepository userRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private UserRoleRepository userRoleRepository;
    @Autowired private StrategyRepository strategyRepository;
    @Autowired private StrategyVersionRepository strategyVersionRepository;
    @Autowired private ExchangeRepository exchangeRepository;
    @Autowired private ExchangeContractSpecRepository contractSpecRepository;
    @Autowired private InstrumentRepository instrumentRepository;
    @Autowired private RiskConfigurationRepository riskConfigurationRepository;
    @Autowired private PortfolioRepository portfolioRepository;
    @Autowired private PortfolioBalanceRepository balanceRepository;
    @Autowired private PortfolioTransactionRepository portfolioTransactionRepository;
    @Autowired private PaperTradingSessionRepository sessionRepository;
    @Autowired private PaperOrderRepository paperOrderRepository;
    @Autowired private PaperPositionRepository paperPositionRepository;
    @Autowired private EmergencyStopEventRepository emergencyStopRepository;
    @Autowired private PaperEmergencyCloseExecutionRepository emergencyCloseExecutionRepository;
    @Autowired private PaperReconciliationRunRepository reconciliationRunRepository;
    @Autowired private PaperMarketDataHealthRepository marketDataHealthRepository;
    @Autowired private ServiceHealthEventRepository serviceHealthEventRepository;
    @Autowired private PaperOperationEvidenceRepository evidenceRepository;
    @Autowired private AuditLogRepository auditLogRepository;

    @Autowired private EmergencyStopService emergencyStopService;
    @Autowired private PortfolioRiskManager portfolioRiskManager;
    @Autowired private PaperOperationalReconciliationService reconciliationService;
    @Autowired private PaperOperationalRiskService paperOperationalRiskService;
    @Autowired private PaperMarketDataHealthService marketDataHealthService;
    @Autowired private PaperTradingService paperTradingService;
    @Autowired private PaperEvidenceCollectionService evidenceCollectionService;
    @Autowired private PaperOperationalNotificationService operationalNotificationService;

    private MockMvc mockMvc;

    @BeforeAll
    static void startDisposableMySql() throws Exception {
        previousDefaultTimeZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        disposableRuntimePassword = generateEphemeralSecret(24);
        disposableMigratorPassword = generateEphemeralSecret(24);
        ephemeralJwtSecret = generateEphemeralSecret(48);

        tempRoot = Files.createTempDirectory("algoforge-mysql-164312-");
        Path dataDir = tempRoot.resolve("mysql-data");
        Path logFile = tempRoot.resolve("mysqld-error.log");
        Files.createDirectories(dataDir);
        ephemeralPort = allocateEphemeralPort();
        Path mysqldExe = Path.of("C:\\Program Files\\MySQL\\MySQL Server 8.0\\bin\\mysqld.exe");

        Process initProc = new ProcessBuilder(
            mysqldExe.toString(),
            "--initialize-insecure",
            "--datadir=" + dataDir.toAbsolutePath(),
            "--log-error=" + logFile.toAbsolutePath()
        ).redirectErrorStream(true).start();
        if (!initProc.waitFor(90, TimeUnit.SECONDS) || initProc.exitValue() != 0) {
            throw new IllegalStateException("mysqld --initialize-insecure failed.");
        }

        mysqldProcess = new ProcessBuilder(
            mysqldExe.toString(),
            "--no-defaults",
            "--basedir=" + mysqldExe.getParent().getParent(),
            "--port=" + ephemeralPort,
            "--bind-address=127.0.0.1",
            "--datadir=" + dataDir.toAbsolutePath(),
            "--log-error=" + logFile.toAbsolutePath(),
            "--log-bin-trust-function-creators=1",
            "--mysqlx=0",
            "--console"
        ).redirectErrorStream(true).start();
        waitUntilReadyAndProvision(ephemeralPort);
    }

    @AfterAll
    static void tearDownDisposableMySql() {
        try {
            cleanupDisposableMySql();
        } finally {
            SecurityContextHolder.clearContext();
            if (previousDefaultTimeZone != null) {
                TimeZone.setDefault(previousDefaultTimeZone);
            }
        }
    }

    @DynamicPropertySource
    static void registerProps(DynamicPropertyRegistry registry) {
        String url = "jdbc:mysql://127.0.0.1:" + ephemeralPort + "/" + DISPOSABLE_DB
            + "?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC&connectionTimeZone=UTC&characterEncoding=UTF-8";
        registry.add("spring.datasource.url", () -> url);
        registry.add("spring.datasource.username", () -> "algoforge_runtime");
        registry.add("spring.datasource.password", () -> disposableRuntimePassword);
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> "12");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
        registry.add("spring.flyway.url", () -> url);
        registry.add("spring.flyway.user", () -> "algoforge_migrator");
        registry.add("spring.flyway.password", () -> disposableMigratorPassword);
        registry.add("spring.flyway.schemas", () -> DISPOSABLE_DB);
        registry.add("spring.flyway.enabled", () -> "true");
        registry.add("spring.flyway.clean-disabled", () -> "true");
        registry.add("algoforge.security.bcrypt-strength", () -> "10");
        registry.add("algoforge.security.jwt.signing-secret", () -> ephemeralJwtSecret);
        registry.add("algoforge.security.jwt.access-token-ttl-seconds", () -> "300");
        registry.add("algoforge.exchange.delta-india.enabled", () -> "false");
        registry.add("algoforge.market-data.delta-india.enabled", () -> "false");
        registry.add("algoforge.market-data.delta-india.ws-enabled", () -> "false");
        registry.add("algoforge.quant-engine.enabled", () -> "false");
        registry.add("algoforge.notification.dispatcher.enabled", () -> "false");
    }

    @BeforeEach
    void setupMvc() {
        SecurityContextHolder.clearContext();
        mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
            .addFilters(springSecurityFilterChain)
            .build();
    }

    @Test
    void medium1ServerSideEmergencyStopResetVerificationEnforcesPersistedEvidence() throws Exception {
        UserEntity userA = ensureUser("m1_op_a", RbacConstants.ROLE_OPERATOR);
        UserEntity userB = ensureUser("m1_op_b", RbacConstants.ROLE_OPERATOR);
        UserEntity riskOfficer = ensureUser("m1_risk_officer", RbacConstants.ROLE_RISK_OFFICER);
        UserEntity admin = ensureUser("m1_admin", RbacConstants.ROLE_ADMIN);

        String jwtA = loginJwt("m1_op_a");
        String jwtB = loginJwt("m1_op_b");
        String riskJwt = loginJwt("m1_risk_officer");
        String adminJwt = loginJwt("m1_admin");

        String portAUuid = createAndSeedPaperPortfolio(jwtA, "M1 Port A", new BigDecimal("10000.00000000"));
        String portBUuid = createAndSeedPaperPortfolio(jwtB, "M1 Port B", new BigDecimal("10000.00000000"));
        PortfolioEntity portA = portfolioRepository.findByExternalUuid(UUID.fromString(portAUuid)).orElseThrow();
        PortfolioEntity portB = portfolioRepository.findByExternalUuid(UUID.fromString(portBUuid)).orElseThrow();

        // Trigger active PORTFOLIO emergency stop on Port A
        EmergencyStopEventEntity stopA = saveActiveStop(portA, riskOfficer, Instant.now().minusSeconds(60));
        UUID stopAUuid = stopA.getExternalUuid();

        // 1. Caller sends exposureReconciled=true, but no reconciliation exists -> MUST fail & lock stays ACTIVE
        mockMvc.perform(post("/api/v1/risk/emergency-stops/" + stopAUuid + "/reset")
                .header("Authorization", "Bearer " + riskJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"clearanceConfirmed\":true,\"exposureReconciled\":true,\"clearanceNote\":\"Spoofed client boolean test\"}"))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.code").value("EMERGENCY_RECONCILIATION_REQUIRED"));
        assertTrue(emergencyStopRepository.findByExternalUuid(stopAUuid).orElseThrow().getIsActive());

        // 2. Reconciliation is BALANCED on Portfolio B only -> Port A reset still rejected
        mockMvc.perform(post("/api/v1/paper/operations/" + portBUuid + "/reconcile")
                .header("Authorization", "Bearer " + jwtB))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("BALANCED"));
        mockMvc.perform(post("/api/v1/risk/emergency-stops/" + stopAUuid + "/reset")
                .header("Authorization", "Bearer " + riskJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"clearanceConfirmed\":true,\"exposureReconciled\":true,\"clearanceNote\":\"Unrelated portfolio recon attempt\"}"))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.code").value("EMERGENCY_RECONCILIATION_REQUIRED"));

        // 3. Reconciliation on Port A is DISCREPANCY_BLOCKED (e.g., cash drift) -> reset rejected
        new TransactionTemplate(transactionManager).executeWithoutResult(st -> {
            PortfolioBalanceEntity bal = balanceRepository.findByPortfolio_IdAndCurrency(portA.getId(), "INR").orElseThrow();
            bal.setCashBalance(new BigDecimal("9990.00000000"));
            balanceRepository.saveAndFlush(bal);
        });
        mockMvc.perform(post("/api/v1/paper/operations/" + portAUuid + "/reconcile")
                .header("Authorization", "Bearer " + jwtA))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("DISCREPANCY_BLOCKED"));
        mockMvc.perform(post("/api/v1/risk/emergency-stops/" + stopAUuid + "/reset")
                .header("Authorization", "Bearer " + riskJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"clearanceConfirmed\":true,\"exposureReconciled\":true,\"clearanceNote\":\"Reset under discrepancy blocked\"}"))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.code").value("EMERGENCY_RECONCILIATION_NOT_BALANCED"));

        // Restore Port A balance -> BALANCED recon at tRecon, then supersede by newer ledger tx
        new TransactionTemplate(transactionManager).executeWithoutResult(st -> {
            PortfolioBalanceEntity bal = balanceRepository.findByPortfolio_IdAndCurrency(portA.getId(), "INR").orElseThrow();
            bal.setCashBalance(new BigDecimal("10000.00000000"));
            balanceRepository.saveAndFlush(bal);
        });
        mockMvc.perform(post("/api/v1/paper/operations/" + portAUuid + "/reconcile")
                .header("Authorization", "Bearer " + jwtA))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("BALANCED"));

        // 4a. Reconciliation is BALANCED but superseded by newer deposit activity -> REJECTED
        Thread.sleep(25);
        mockMvc.perform(post("/api/v1/portfolios/" + portAUuid + "/transactions")
                .header("Authorization", "Bearer " + jwtA)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"expectedScope":"PAPER","idempotencyKey":"m1-newer-%s","entryType":"DEPOSIT",
                     "settlementCurrency":"INR","signedAmountSettlement":"100.00000000"}
                    """.formatted(UUID.randomUUID())))
            .andExpect(status().isCreated());
        mockMvc.perform(post("/api/v1/risk/emergency-stops/" + stopAUuid + "/reset")
                .header("Authorization", "Bearer " + riskJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"clearanceConfirmed\":true,\"clearanceNote\":\"Superseded recon rejection\"}"))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.code").value("EMERGENCY_RECONCILIATION_SUPERSEDED"));

        // 4b. Reconciliation predating stop trigger (stale) -> REJECTED
        Instant reconTime = reconciliationRunRepository
            .findTop1ByPortfolio_IdOrderByReconciledAtUtcDescIdDesc(portA.getId()).orElseThrow().getReconciledAtUtc();
        EmergencyStopEventEntity newerStop = saveActiveStop(portA, riskOfficer, reconTime.plusSeconds(30));
        mockMvc.perform(post("/api/v1/risk/emergency-stops/" + newerStop.getExternalUuid() + "/reset")
                .header("Authorization", "Bearer " + riskJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"clearanceConfirmed\":true,\"clearanceNote\":\"Stale recon before stop trigger\"}"))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.code").value("EMERGENCY_RECONCILIATION_STALE"));
        // Clear newerStop directly in test setup so stopA remains the focus
        new TransactionTemplate(transactionManager).executeWithoutResult(st -> {
            EmergencyStopEventEntity s = emergencyStopRepository.findById(newerStop.getId()).orElseThrow();
            s.setIsActive(false);
            s.setResetAtUtc(Instant.now());
            emergencyStopRepository.saveAndFlush(s);
        });

        // Re-reconcile cleanly -> BALANCED at current time
        mockMvc.perform(post("/api/v1/paper/operations/" + portAUuid + "/reconcile")
                .header("Authorization", "Bearer " + jwtA))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("BALANCED"));

        // 5. Emergency close IN_PROGRESS (pending) -> REJECTED
        PaperEmergencyCloseExecutionEntity exec1 = saveCloseExecution(
            portA, stopA, PaperEmergencyCloseStatus.IN_PROGRESS, Instant.now().minusSeconds(5), null, 0, 0, 0
        );
        mockMvc.perform(post("/api/v1/risk/emergency-stops/" + stopAUuid + "/reset")
                .header("Authorization", "Bearer " + riskJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"clearanceConfirmed\":true,\"clearanceNote\":\"Attempt reset with IN_PROGRESS close\"}"))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.code").value("EMERGENCY_CLOSE_PENDING"));

        // 6. Emergency close FAILED -> REJECTED
        new TransactionTemplate(transactionManager).executeWithoutResult(st -> {
            PaperEmergencyCloseExecutionEntity ex = emergencyCloseExecutionRepository.findById(exec1.getId()).orElseThrow();
            ex.setExecutionStatus(PaperEmergencyCloseStatus.FAILED);
            ex.setFailedOperationsCount(1);
            ex.setUnresolvedPositionsCount(1);
            emergencyCloseExecutionRepository.saveAndFlush(ex);
        });
        mockMvc.perform(post("/api/v1/risk/emergency-stops/" + stopAUuid + "/reset")
                .header("Authorization", "Bearer " + riskJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"clearanceConfirmed\":true,\"clearanceNote\":\"Attempt reset with FAILED close\"}"))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.code").value("EMERGENCY_CLOSE_UNRESOLVED"));

        // 7. Multiple emergency-close records exist and one is unresolved (COMPLETED followed by PARTIAL_FAILURE) -> REJECTED
        new TransactionTemplate(transactionManager).executeWithoutResult(st -> {
            PaperEmergencyCloseExecutionEntity ex = emergencyCloseExecutionRepository.findById(exec1.getId()).orElseThrow();
            ex.setExecutionStatus(PaperEmergencyCloseStatus.COMPLETED);
            ex.setFailedOperationsCount(0);
            ex.setUnresolvedOrdersCount(0);
            ex.setUnresolvedPositionsCount(0);
            ex.setCompletedAtUtc(Instant.now().minusSeconds(3));
            emergencyCloseExecutionRepository.saveAndFlush(ex);
        });
        PaperEmergencyCloseExecutionEntity exec2Partial = saveCloseExecution(
            portA, stopA, PaperEmergencyCloseStatus.PARTIAL_FAILURE, Instant.now().minusSeconds(1), null, 1, 0, 1
        );
        mockMvc.perform(post("/api/v1/risk/emergency-stops/" + stopAUuid + "/reset")
                .header("Authorization", "Bearer " + riskJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"clearanceConfirmed\":true,\"clearanceNote\":\"Multiple close records one unresolved\"}"))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.code").value("EMERGENCY_CLOSE_UNRESOLVED"));

        // Retry resolves exec2 cleanly -> COMPLETED, and fresh post-close reconciliation runs
        new TransactionTemplate(transactionManager).executeWithoutResult(st -> {
            PaperEmergencyCloseExecutionEntity ex = emergencyCloseExecutionRepository.findById(exec2Partial.getId()).orElseThrow();
            ex.setExecutionStatus(PaperEmergencyCloseStatus.COMPLETED);
            ex.setFailedOperationsCount(0);
            ex.setUnresolvedOrdersCount(0);
            ex.setUnresolvedPositionsCount(0);
            ex.setCompletedAtUtc(Instant.now());
            emergencyCloseExecutionRepository.saveAndFlush(ex);
        });
        // Even with COMPLETED close, recon still predates COMPLETED close if close happened just now -> check then reconcile
        mockMvc.perform(post("/api/v1/paper/operations/" + portAUuid + "/reconcile")
                .header("Authorization", "Bearer " + jwtA))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("BALANCED"));

        // 8. Unauthorized user (OPERATOR, ADMIN) rejected (403)
        mockMvc.perform(post("/api/v1/risk/emergency-stops/" + stopAUuid + "/reset")
                .header("Authorization", "Bearer " + jwtA)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"clearanceConfirmed\":true,\"clearanceNote\":\"Operator unauthorized reset attempt\"}"))
            .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/risk/emergency-stops/" + stopAUuid + "/reset")
                .header("Authorization", "Bearer " + adminJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"clearanceConfirmed\":true,\"clearanceNote\":\"Admin unauthorized reset attempt\"}"))
            .andExpect(status().isForbidden());
        assertTrue(emergencyStopRepository.findByExternalUuid(stopAUuid).orElseThrow().getIsActive());

        // 9. Simulated restart recovery followed by concurrent duplicate RISK_OFFICER resets -> both idempotently active=false
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        Future<EmergencyStopResponse> f1 = pool.submit(() -> {
            authenticateUser(riskOfficer, List.of(RbacConstants.PERM_KILL_SWITCH_RESET, RbacConstants.PERM_AUDIT_READ));
            ready.countDown();
            go.await(5, TimeUnit.SECONDS);
            try {
                return emergencyStopService.resetEmergencyStop(
                    stopAUuid,
                    new ResetEmergencyStopRequest(true, null, "Concurrent verified server-side reset #1"),
                    riskOfficer.getId(), true, "127.0.0.1", "corr-reset-conc-1"
                );
            } finally {
                SecurityContextHolder.clearContext();
            }
        });
        Future<EmergencyStopResponse> f2 = pool.submit(() -> {
            authenticateUser(riskOfficer, List.of(RbacConstants.PERM_KILL_SWITCH_RESET, RbacConstants.PERM_AUDIT_READ));
            ready.countDown();
            go.await(5, TimeUnit.SECONDS);
            try {
                return emergencyStopService.resetEmergencyStop(
                    stopAUuid,
                    new ResetEmergencyStopRequest(true, null, "Concurrent verified server-side reset #2"),
                    riskOfficer.getId(), true, "127.0.0.1", "corr-reset-conc-2"
                );
            } finally {
                SecurityContextHolder.clearContext();
            }
        });
        ready.await(5, TimeUnit.SECONDS);
        go.countDown();
        EmergencyStopResponse r1 = f1.get(15, TimeUnit.SECONDS);
        EmergencyStopResponse r2 = f2.get(15, TimeUnit.SECONDS);
        pool.shutdownNow();
        assertFalse(r1.active());
        assertFalse(r2.active());
        assertNotNull(r1.resetAtUtc());
        assertEquals(
            r1.resetAtUtc().truncatedTo(ChronoUnit.MICROS),
            r2.resetAtUtc().truncatedTo(ChronoUnit.MICROS)
        );

        // Verify auditable evidence & audit log entries persisted (both rejections and clearance)
        assertFalse(evidenceRepository
            .findByPortfolio_IdAndEvidenceCategoryOrderByEventTimeUtcDescIdDesc(portA.getId(), "EMERGENCY_STOP_RESET", PageRequest.of(0, 5))
            .isEmpty());
        assertFalse(auditLogRepository.findAll().stream()
            .filter(a -> "EMERGENCY_STOP_RESET_REJECTED".equals(a.getEventType()))
            .toList()
            .isEmpty());
    }

    @Test
    void medium2MissingPortfolioBalanceBlocksInitializedAndActivePaperPortfoliosButAllowsUninitialized() throws Exception {
        UserEntity op = ensureUser("m2_op", RbacConstants.ROLE_OPERATOR);
        UserEntity riskOfficer = ensureUser("m2_risk", RbacConstants.ROLE_RISK_OFFICER);
        String jwt = loginJwt("m2_op");
        String riskJwt = loginJwt("m2_risk");

        // 1. Legitimately uninitialized portfolio (0 balances, 0 txs, 0 sessions, 0 positions) -> BALANCED & no fabricated balance
        PortfolioEntity uninitPort = new TransactionTemplate(transactionManager).execute(st -> {
            PortfolioEntity p = new PortfolioEntity();
            p.setExternalUuid(UuidV7Generator.generate());
            p.setUser(op);
            p.setAccountScope(AccountScope.PAPER);
            p.setPortfolioName("M2 Uninitialized Paper");
            p.setReportingCurrency("INR");
            p.setIsActive(Boolean.TRUE);
            return portfolioRepository.saveAndFlush(p);
        });
        authenticateUser(
            op,
            List.of(RbacConstants.PERM_PAPER_TRADE_EXECUTE, RbacConstants.PERM_PAPER_READ, RbacConstants.PERM_PORTFOLIO_READ)
        );
        PaperOperationalReconciliationRunResponse uninitRecon = reconciliationService.runOperationalReconciliation(
            uninitPort.getExternalUuid(), LocalDate.now(), "INR", op.getId(), false, "127.0.0.1", "corr-m2-uninit"
        );
        assertEquals(PaperReconciliationStatus.BALANCED, uninitRecon.status());
        assertTrue(balanceRepository.findByPortfolio_Id(uninitPort.getId()).isEmpty());

        // 2. Initialized PAPER portfolio (seeded via DEPOSIT) with missing balance row -> DISCREPANCY_BLOCKED
        String initUuid = createAndSeedPaperPortfolio(jwt, "M2 Initialized Missing Bal", new BigDecimal("10000.00000000"));
        PortfolioEntity initPort = portfolioRepository.findByExternalUuid(UUID.fromString(initUuid)).orElseThrow();
        new TransactionTemplate(transactionManager).executeWithoutResult(st -> {
            PortfolioBalanceEntity b = balanceRepository.findByPortfolio_IdAndCurrency(initPort.getId(), "INR").orElseThrow();
            balanceRepository.delete(b);
            balanceRepository.flush();
        });
        authenticateUser(
            op,
            List.of(RbacConstants.PERM_PAPER_TRADE_EXECUTE, RbacConstants.PERM_PAPER_READ, RbacConstants.PERM_PORTFOLIO_READ)
        );
        PaperOperationalReconciliationRunResponse missingBalRecon1 = reconciliationService.runOperationalReconciliation(
            initPort.getExternalUuid(), LocalDate.now(), "INR", op.getId(), false, "127.0.0.1", "corr-m2-miss-1"
        );
        assertEquals(PaperReconciliationStatus.DISCREPANCY_BLOCKED, missingBalRecon1.status());
        assertTrue(missingBalRecon1.entryBlocked());
        assertTrue(missingBalRecon1.discrepancies().stream().anyMatch(d -> d.contains("Missing mandatory portfolio_balances")));
        assertTrue(balanceRepository.findByPortfolio_Id(initPort.getId()).isEmpty());

        // Repeated reconciliation remains deterministically DISCREPANCY_BLOCKED without fabricating balance
        PaperOperationalReconciliationRunResponse missingBalRecon2 = reconciliationService.runOperationalReconciliation(
            initPort.getExternalUuid(), LocalDate.now(), "INR", op.getId(), false, "127.0.0.1", "corr-m2-miss-2"
        );
        assertEquals(PaperReconciliationStatus.DISCREPANCY_BLOCKED, missingBalRecon2.status());
        assertTrue(balanceRepository.findByPortfolio_Id(initPort.getId()).isEmpty());

        // 3. Active PAPER portfolio (open position preserved, new entries blocked) with missing balance -> DISCREPANCY_BLOCKED
        InstrumentEntity btc = ensureInstrument("BTC", "Bitcoin Perpetual");
        ExchangeEntity delta = exchangeRepository.findByExchangeCode("DELTA_INDIA").orElseThrow();
        ExchangeContractSpecEntity btcSpec = ensureContractSpec(delta, btc, "BTCUSD", Instant.parse("2026-02-01T00:00:00Z"), true);
        RiskConfigurationEntity rc = ensureRiskConfig(op, riskJwt, "M2_RISK");
        StrategyVersionEntity sv = ensurePaperStrategy(op, "m2-strat");
        PaperTradingSessionEntity sess = createSession(op, initPort, sv, rc);
        PaperPositionEntity openPos = new TransactionTemplate(transactionManager).execute(st -> {
            PaperPositionEntity pos = new PaperPositionEntity();
            pos.setExternalUuid(UuidV7Generator.generate());
            pos.setPortfolio(initPort);
            pos.setPaperTradingSession(sess);
            pos.setStrategyVersion(sv);
            pos.setInstrument(btc);
            pos.setDirection(TradeSide.LONG);
            pos.setStatus(PositionStatus.OPEN);
            pos.setSettlementCurrency("INR");
            pos.setQuantity(new BigDecimal("0.010000000000"));
            pos.setEntryPrice(new BigDecimal("50000.00000000"));
            pos.setMarkPrice(new BigDecimal("50000.00000000"));
            pos.setLeverage(new BigDecimal("2.0000"));
            pos.setOpenedAtUtc(Instant.now());
            return paperPositionRepository.saveAndFlush(pos);
        });

        authenticateUser(
            op,
            List.of(RbacConstants.PERM_PAPER_TRADE_EXECUTE, RbacConstants.PERM_PAPER_READ, RbacConstants.PERM_PORTFOLIO_READ)
        );
        marketDataHealthService.recordObservation(
            new RecordMarketObservationRequest(
                "BTCUSD", new BigDecimal("50000"), new BigDecimal("50010"), new BigDecimal("50005"),
                Instant.now(), null, false, null
            ),
            initPort, op.getId(), "corr-m2-md"
        );

        PaperOperationalReconciliationRunResponse activeMissingRecon = reconciliationService.runOperationalReconciliation(
            initPort.getExternalUuid(), LocalDate.now(), "INR", op.getId(), false, "127.0.0.1", "corr-m2-active"
        );
        assertEquals(PaperReconciliationStatus.DISCREPANCY_BLOCKED, activeMissingRecon.status());
        assertEquals(PositionStatus.OPEN, paperPositionRepository.findById(openPos.getId()).orElseThrow().getStatus());

        // New entry MUST be blocked while discrepancy persists
        BusinessRuleViolationException entryBlockedEx = assertThrows(BusinessRuleViolationException.class, () ->
            paperTradingService.submitEntrySignal(
                new SubmitPaperEntryRequest(
                    sess.getExternalUuid().toString(), btc.getExternalUuid().toString(), btcSpec.getExternalUuid().toString(),
                    TradeSide.LONG, OrderType.MARKET, new BigDecimal("0.010000000000"),
                    new BigDecimal("50005.00000000"), new BigDecimal("49500.00000000"), "m2-entry-blocked",
                    new SimulatedMarketObservationInput(
                        new BigDecimal("50000"), new BigDecimal("50010"), new BigDecimal("50005"),
                        new BigDecimal("5"), Instant.now().minusSeconds(1)
                    ),
                    new SimulationCostAssumptionsInput(new BigDecimal("5"), BigDecimal.ZERO, FeeRole.TAKER),
                    "M2_RISK"
                ),
                op.getId(),
                SecurityContextHolder.getContext().getAuthentication().getAuthorities(),
                "127.0.0.1",
                "corr-m2-entry"
            )
        );
        assertEquals("PAPER_RECONCILIATION_DISCREPANCY_BLOCKED", entryBlockedEx.getErrorCode());

        // 4. Cash mismatch, locked margin mismatch, available balance mismatch, then exact restoration
        Long latestTxId = portfolioTransactionRepository
            .findByPortfolio_IdAndSettlementCurrencyAndIdGreaterThanOrderByIdAsc(
                initPort.getId(), "INR", 0L, PageRequest.of(0, 10)
            ).getContent().get(0).getId();

        new TransactionTemplate(transactionManager).executeWithoutResult(st -> {
            PortfolioBalanceEntity restored = new PortfolioBalanceEntity();
            restored.setPortfolio(initPort);
            restored.setCurrency("INR");
            restored.setCashBalance(new BigDecimal("9900.00000000")); // cash mismatch
            restored.setLockedMargin(new BigDecimal("50.00000000")); // margin mismatch
            restored.setAvailableBalance(new BigDecimal("9800.00000000")); // available mismatch
            restored.setRealizedNetPnlCumulative(BigDecimal.ZERO.setScale(8));
            restored.setUnrealizedGrossPnlCurrent(BigDecimal.ZERO.setScale(8));
            restored.setTotalEquityCurrency(new BigDecimal("9900.00000000"));
            restored.setLastReconciledTxId(latestTxId);
            balanceRepository.saveAndFlush(restored);
        });
        PaperOperationalReconciliationRunResponse mismatchRecon = reconciliationService.runOperationalReconciliation(
            initPort.getExternalUuid(), LocalDate.now(), "INR", op.getId(), false, "127.0.0.1", "corr-m2-mismatch"
        );
        assertEquals(PaperReconciliationStatus.DISCREPANCY_BLOCKED, mismatchRecon.status());
        assertTrue(mismatchRecon.discrepancies().stream().anyMatch(d -> d.contains("Cash balance mismatch")));
        assertTrue(mismatchRecon.discrepancies().stream().anyMatch(d -> d.contains("Locked margin mismatch")));
        assertTrue(mismatchRecon.discrepancies().stream().anyMatch(d -> d.contains("Available balance mismatch")));

        // Restore exact balance matching ledger -> BALANCED and entry gating clears cleanly
        new TransactionTemplate(transactionManager).executeWithoutResult(st -> {
            PortfolioBalanceEntity bal = balanceRepository.findByPortfolio_IdAndCurrency(initPort.getId(), "INR").orElseThrow();
            bal.setCashBalance(new BigDecimal("10000.00000000"));
            bal.setLockedMargin(BigDecimal.ZERO.setScale(8));
            bal.setAvailableBalance(new BigDecimal("10000.00000000"));
            bal.setRealizedNetPnlCumulative(BigDecimal.ZERO.setScale(8));
            bal.setTotalEquityCurrency(new BigDecimal("10000.00000000"));
            bal.setLastReconciledTxId(latestTxId);
            balanceRepository.saveAndFlush(bal);
        });
        PaperOperationalReconciliationRunResponse recoveredRecon = reconciliationService.runOperationalReconciliation(
            initPort.getExternalUuid(), LocalDate.now(), "INR", op.getId(), false, "127.0.0.1", "corr-m2-ok"
        );
        assertEquals(PaperReconciliationStatus.BALANCED, recoveredRecon.status());
        assertFalse(recoveredRecon.entryBlocked());
        reconciliationService.assertPortfolioNotBlocked(initPort.getId());
    }

    @Test
    void low3ContractSpecValidationRejectsWrongSymbolUnsupportedInactiveAndMissingSpecs() throws Exception {
        UserEntity op = ensureUser("l3_op", RbacConstants.ROLE_OPERATOR);
        UserEntity riskOfficer = ensureUser("l3_risk", RbacConstants.ROLE_RISK_OFFICER);
        String jwt = loginJwt("l3_op");
        String riskJwt = loginJwt("l3_risk");

        String portUuid = createAndSeedPaperPortfolio(jwt, "L3 Port", "USD", new BigDecimal("10000.00000000"));
        ensureRiskConfig(op, riskJwt, "L3_RISK");
        StrategyVersionEntity sv = ensurePaperStrategy(op, "l3-strat");

        InstrumentEntity btc = ensureInstrument("BTC", "Bitcoin Perpetual");
        InstrumentEntity eth = ensureInstrument("ETH", "Ethereum Perpetual");
        ExchangeEntity delta = exchangeRepository.findByExchangeCode("DELTA_INDIA").orElseThrow();

        ExchangeContractSpecEntity validBtcSpec = ensureContractSpec(delta, btc, "BTCUSD", "USD", Instant.parse("2026-03-01T00:00:00Z"), true);
        ExchangeContractSpecEntity wrongSymForBtc = createCustomContractSpec(
            delta, btc, "ETHUSD", "USD", Instant.parse("2025-11-01T00:00:00Z"), null, "live", "operational"
        );
        ExchangeContractSpecEntity unsupportedSpec = createCustomContractSpec(
            delta, btc, "BTCUSDT", "USD", Instant.parse("2025-10-01T00:00:00Z"), null, "live", "operational"
        );
        ExchangeContractSpecEntity inactiveSpec = createCustomContractSpec(
            delta, btc, "BTCUSD", "USD", Instant.parse("2025-09-01T00:00:00Z"), null, "suspended", "halted"
        );
        ExchangeContractSpecEntity mismatchedEthSpec = ensureContractSpec(delta, eth, "ETHUSD", "USD", Instant.parse("2026-03-01T00:00:00Z"), true);

        authenticateUser(op, List.of(RbacConstants.PERM_PAPER_TRADE_EXECUTE));

        // 1. Valid instrument ID + approved BTCUSD symbol -> ALLOWED (preserves exact spec precision)
        var validDecision = portfolioRiskManager.evaluateEntry(
            riskReq(portUuid, sv.getExternalUuid().toString(), btc.getExternalUuid().toString(), validBtcSpec.getExternalUuid().toString(), "l3-ok"),
            op.getId(), SecurityContextHolder.getContext().getAuthentication().getAuthorities(), "127.0.0.1", "corr-l3-1"
        );
        assertTrue(validDecision.allowed());

        // 2. Correct BTC ID + wrong ETHUSD symbol -> CONTRACT_SPEC_SYMBOL_MISMATCH
        BusinessRuleViolationException wrongSymEx = assertThrows(BusinessRuleViolationException.class, () ->
            portfolioRiskManager.evaluateEntry(
                riskReq(portUuid, sv.getExternalUuid().toString(), btc.getExternalUuid().toString(), wrongSymForBtc.getExternalUuid().toString(), "l3-wsym"),
                op.getId(), SecurityContextHolder.getContext().getAuthentication().getAuthorities(), "127.0.0.1", "corr-l3-2"
            )
        );
        assertEquals("CONTRACT_SPEC_SYMBOL_MISMATCH", wrongSymEx.getErrorCode());

        // 3. Unsupported symbol (BTCUSDT) -> UNSUPPORTED_CONTRACT_SYMBOL
        BusinessRuleViolationException unsupEx = assertThrows(BusinessRuleViolationException.class, () ->
            portfolioRiskManager.evaluateEntry(
                riskReq(portUuid, sv.getExternalUuid().toString(), btc.getExternalUuid().toString(), unsupportedSpec.getExternalUuid().toString(), "l3-unsup"),
                op.getId(), SecurityContextHolder.getContext().getAuthentication().getAuthorities(), "127.0.0.1", "corr-l3-3"
            )
        );
        assertEquals("UNSUPPORTED_CONTRACT_SYMBOL", unsupEx.getErrorCode());

        // 4. Inactive / non-operational contract spec -> CONTRACT_SPEC_INACTIVE
        BusinessRuleViolationException inactiveEx = assertThrows(BusinessRuleViolationException.class, () ->
            portfolioRiskManager.evaluateEntry(
                riskReq(portUuid, sv.getExternalUuid().toString(), btc.getExternalUuid().toString(), inactiveSpec.getExternalUuid().toString(), "l3-inact"),
                op.getId(), SecurityContextHolder.getContext().getAuthentication().getAuthorities(), "127.0.0.1", "corr-l3-4"
            )
        );
        assertEquals("CONTRACT_SPEC_INACTIVE", inactiveEx.getErrorCode());

        // 5. Missing contract spec (unknown UUID -> 404; null spec -> fails closed without fallback)
        assertThrows(ResourceNotFoundException.class, () ->
            portfolioRiskManager.evaluateEntry(
                riskReq(portUuid, sv.getExternalUuid().toString(), btc.getExternalUuid().toString(), UUID.randomUUID().toString(), "l3-miss-uuid"),
                op.getId(), SecurityContextHolder.getContext().getAuthentication().getAuthorities(), "127.0.0.1", "corr-l3-5a"
            )
        );
        var nullSpecDecision = portfolioRiskManager.evaluateEntry(
            riskReq(portUuid, sv.getExternalUuid().toString(), btc.getExternalUuid().toString(), null, "l3-null-spec"),
            op.getId(), SecurityContextHolder.getContext().getAuthentication().getAuthorities(), "127.0.0.1", "corr-l3-5b"
        );
        assertFalse(nullSpecDecision.allowed());
        assertTrue(nullSpecDecision.reasonCodes().contains("CONTRACT_SPEC_UNVERIFIED"));

        // 6. Mismatched instrument-to-contract mapping (BTC instrument + ETH spec) -> CONTRACT_SPEC_INSTRUMENT_MISMATCH
        BusinessRuleViolationException mismatchEx = assertThrows(BusinessRuleViolationException.class, () ->
            portfolioRiskManager.evaluateEntry(
                riskReq(portUuid, sv.getExternalUuid().toString(), btc.getExternalUuid().toString(), mismatchedEthSpec.getExternalUuid().toString(), "l3-mismatch"),
                op.getId(), SecurityContextHolder.getContext().getAuthentication().getAuthorities(), "127.0.0.1", "corr-l3-6"
            )
        );
        assertEquals("CONTRACT_SPEC_INSTRUMENT_MISMATCH", mismatchEx.getErrorCode());
    }

    @Test
    void low1AndLow4ServiceBoundaryAuthorizationAndFastRestartMarketDataIsolation() throws Exception {
        UserEntity userA = ensureUser("l14_op_a", RbacConstants.ROLE_OPERATOR);
        UserEntity userB = ensureUser("l14_op_b", RbacConstants.ROLE_OPERATOR);
        UserEntity viewer = ensureUser("l14_viewer", RbacConstants.ROLE_VIEWER);
        UserEntity riskOfficer = ensureUser("l14_risk", RbacConstants.ROLE_RISK_OFFICER);

        String jwtA = loginJwt("l14_op_a");
        String portAUuid = createAndSeedPaperPortfolio(jwtA, "L14 Port A", new BigDecimal("10000.00000000"));
        PortfolioEntity portA = portfolioRepository.findByExternalUuid(UUID.fromString(portAUuid)).orElseThrow();
        UUID portAUuidObj = portA.getExternalUuid();

        // Seed IN_APP dispatch for userB
        operationalNotificationService.emitOperationalAlert(
            userB.getId(), "PAPER_EMERGENCY_CLOSE", OperationalAlertSeverity.WARNING,
            "L14_TEST", "UserB Alert", "Scoped alert", Map.of("k", "v"), "l14-b-1", "corr-l14-1", null, null, null
        );

        // LOW-1 direct service boundary enforcement
        SecurityContextHolder.clearContext();
        assertThrows(AuthenticationCredentialsNotFoundException.class, () ->
            evidenceCollectionService.listPortfolioEvidence(portAUuidObj, null, userA.getId(), false, 0, 10)
        );
        assertThrows(AuthenticationCredentialsNotFoundException.class, () ->
            operationalNotificationService.listRecentDispatches(userB.getId(), 0, 10)
        );

        authenticateUser(viewer, List.of("STRATEGY_READ"));
        assertThrows(AccessDeniedException.class, () ->
            evidenceCollectionService.listPortfolioReports(portAUuidObj, PaperReportType.DAILY, userA.getId(), false, 0, 10)
        );
        assertThrows(AccessDeniedException.class, () ->
            operationalNotificationService.listRecentDispatches(userB.getId(), 0, 10)
        );

        // User A cannot spoof actorUserId or read User B's notifications directly
        authenticateUser(userA, List.of(RbacConstants.PERM_PAPER_READ));
        assertThrows(UnauthorizedOperationException.class, () ->
            operationalNotificationService.listRecentDispatches(userB.getId(), 0, 10)
        );
        assertThrows(UnauthorizedOperationException.class, () ->
            evidenceCollectionService.listPortfolioEvidence(portAUuidObj, null, userB.getId(), true, 0, 10)
        );
        // Risk Officer with AUDIT_READ + PAPER_READ succeeds cleanly
        authenticateUser(riskOfficer, List.of(RbacConstants.PERM_PAPER_READ, RbacConstants.PERM_AUDIT_READ));
        assertNotNull(evidenceCollectionService.listPortfolioEvidence(portAUuidObj, null, riskOfficer.getId(), true, 0, 10));
        assertNotNull(operationalNotificationService.listRecentDispatches(userB.getId(), 0, 10));

        // LOW-4 Spring integration fast-restart test: persisted HEALTHY DB row blocked on fresh service boot
        InstrumentEntity btc = ensureInstrument("BTC", "Bitcoin Perpetual");
        Instant t0 = Instant.now();
        authenticateUser(userA, List.of(RbacConstants.PERM_PAPER_TRADE_EXECUTE));
        marketDataHealthService.recordObservation(
            new RecordMarketObservationRequest(
                "BTCUSD", new BigDecimal("50000"), new BigDecimal("50010"), new BigDecimal("50005"), t0, null, false, null
            ),
            portA, userA.getId(), "corr-l4-pre"
        );
        marketDataHealthService.assertHealthyForEntry(btc);

        // Construct fresh PaperMarketDataHealthService instance backed by same persisted DB row (simulates fast restart)
        PaperMarketDataHealthService restartedHealthService = new PaperMarketDataHealthService(
            marketDataHealthRepository,
            instrumentRepository,
            serviceHealthEventRepository,
            operationalNotificationService,
            evidenceCollectionService,
            Clock.systemUTC(),
            60L
        );
        assertThrows(BusinessRuleViolationException.class, () -> restartedHealthService.assertHealthyForEntry(btc));
        // Duplicate replay does not clear restart lock (run inside TransactionTemplate matching Spring @Transactional proxy)
        new TransactionTemplate(transactionManager).executeWithoutResult(st ->
            restartedHealthService.recordObservation(
                new RecordMarketObservationRequest(
                    "BTCUSD", new BigDecimal("50000"), new BigDecimal("50010"), new BigDecimal("50005"), t0, null, false, null
                ),
                portA, userA.getId(), "corr-l4-dup"
            )
        );
        assertThrows(BusinessRuleViolationException.class, () -> restartedHealthService.assertHealthyForEntry(btc));

        // Fresh valid observation recovers cleanly in restarted instance
        new TransactionTemplate(transactionManager).executeWithoutResult(st ->
            restartedHealthService.recordObservation(
                new RecordMarketObservationRequest(
                    "BTCUSD", new BigDecimal("50020"), new BigDecimal("50030"), new BigDecimal("50025"),
                    t0.plusMillis(100), null, false, null
                ),
                portA, userA.getId(), "corr-l4-fresh"
            )
        );
        restartedHealthService.assertHealthyForEntry(btc);
        SecurityContextHolder.clearContext();
    }

    private static RiskEntryEvaluationRequest riskReq(
        String portUuid, String svUuid, String instUuid, String specUuid, String idempKey
    ) {
        return new RiskEntryEvaluationRequest(
            portUuid, AccountScope.PAPER, svUuid, instUuid, specUuid, false,
            TradeSide.LONG, new BigDecimal("50000"), new BigDecimal("49500"),
            new BigDecimal("0.05"), new BigDecimal("5.0000"), BigDecimal.ZERO, BigDecimal.ZERO,
            idempKey, false, "L3_RISK"
        );
    }

    private EmergencyStopEventEntity saveActiveStop(PortfolioEntity portfolio, UserEntity actor, Instant triggeredAtUtc) {
        return new TransactionTemplate(transactionManager).execute(st -> {
            EmergencyStopEventEntity stop = new EmergencyStopEventEntity();
            stop.setExternalUuid(UuidV7Generator.generate());
            stop.setPortfolio(portfolio);
            stop.setTriggeredByUser(actor);
            stop.setTriggerSource(EmergencyStopTriggerSource.MANUAL_OPERATOR);
            stop.setScope(EmergencyStopScope.PORTFOLIO);
            stop.setIsActive(Boolean.TRUE);
            stop.setCancelledOrdersCount(0);
            stop.setReason("Phase 16.4.3.12 test stop");
            stop.setTriggeredAtUtc(triggeredAtUtc);
            return emergencyStopRepository.saveAndFlush(stop);
        });
    }

    private PaperEmergencyCloseExecutionEntity saveCloseExecution(
        PortfolioEntity portfolio,
        EmergencyStopEventEntity stop,
        PaperEmergencyCloseStatus status,
        Instant startedAtUtc,
        Instant completedAtUtc,
        int failedOps,
        int unresolvedOrders,
        int unresolvedPositions
    ) {
        return new TransactionTemplate(transactionManager).execute(st -> {
            PaperEmergencyCloseExecutionEntity exec = new PaperEmergencyCloseExecutionEntity();
            exec.setExternalUuid(UuidV7Generator.generate());
            exec.setPortfolio(portfolio);
            exec.setEmergencyStopEvent(stop);
            exec.setExecutionStatus(status);
            exec.setFailedOperationsCount(failedOps);
            exec.setUnresolvedOrdersCount(unresolvedOrders);
            exec.setUnresolvedPositionsCount(unresolvedPositions);
            exec.setCorrelationId("corr-exec-" + UUID.randomUUID().toString().substring(0, 8));
            exec.setStartedAtUtc(startedAtUtc);
            exec.setCompletedAtUtc(completedAtUtc);
            exec.setUpdatedAtUtc(Instant.now());
            return emergencyCloseExecutionRepository.saveAndFlush(exec);
        });
    }

    private UserEntity ensureUser(String username, String roleCode) {
        return new TransactionTemplate(transactionManager).execute(st -> userRepository.findByUsername(username).orElseGet(() -> {
            UserEntity u = new UserEntity();
            u.setExternalUuid(UuidV7Generator.generate());
            u.setUsername(username);
            u.setEmail(username + "@algoforge.local");
            u.setDisplayName(username);
            u.setPasswordHash(passwordEncoder.encode("StrongPass#2026"));
            u.setAccountStatus(AccountStatus.ACTIVE);
            u.setPreferredTimezone("Asia/Kolkata");
            u.setFailedLoginAttempts(0);
            UserEntity saved = userRepository.saveAndFlush(u);
            RoleEntity role = roleRepository.findByRoleCode(roleCode).orElseThrow();
            UserRoleEntity ur = new UserRoleEntity();
            ur.setId(new UserRoleId(saved.getId(), role.getId()));
            ur.setUser(saved);
            ur.setRole(role);
            ur.setGrantedAtUtc(Instant.now());
            userRoleRepository.saveAndFlush(ur);
            return saved;
        }));
    }

    private String loginJwt(String username) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"identifier\":\"%s\",\"password\":\"StrongPass#2026\"}".formatted(username)))
            .andExpect(status().isOk())
            .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).path("data").path("accessToken").asString();
    }

    private String createAndSeedPaperPortfolio(String jwt, String name, BigDecimal cash) throws Exception {
        return createAndSeedPaperPortfolio(jwt, name, "INR", cash);
    }

    private String createAndSeedPaperPortfolio(String jwt, String name, String currency, BigDecimal cash) throws Exception {
        MvcResult createRes = mockMvc.perform(post("/api/v1/portfolios")
                .header("Authorization", "Bearer " + jwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"accountScope\":\"PAPER\",\"portfolioName\":\"%s\",\"reportingCurrency\":\"%s\"}"
                    .formatted(name, currency)))
            .andExpect(status().isCreated())
            .andReturn();
        String portUuid = objectMapper.readTree(createRes.getResponse().getContentAsString()).path("data").path("externalUuid").asString();
        mockMvc.perform(post("/api/v1/portfolios/" + portUuid + "/transactions")
                .header("Authorization", "Bearer " + jwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"expectedScope":"PAPER","idempotencyKey":"seed-%s","entryType":"DEPOSIT",
                     "settlementCurrency":"%s","signedAmountSettlement":"%s"}
                    """.formatted(portUuid, currency, cash.toPlainString())))
            .andExpect(status().isCreated());
        return portUuid;
    }

    private RiskConfigurationEntity ensureRiskConfig(UserEntity user, String riskJwt, String code) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/risk/configurations/initialize-paper-defaults?targetUserId=" + user.getId())
                .header("Authorization", "Bearer " + riskJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"profileCode\":\"%s\",\"profileName\":\"%s\",\"reason\":\"Initialize risk defaults\"}".formatted(code, code)))
            .andExpect(status().isCreated())
            .andReturn();
        String rcUuid = objectMapper.readTree(res.getResponse().getContentAsString()).path("data").path("externalUuid").asString();
        return riskConfigurationRepository.findByExternalUuid(UUID.fromString(rcUuid)).orElseThrow();
    }

    private StrategyVersionEntity ensurePaperStrategy(UserEntity owner, String slug) {
        return new TransactionTemplate(transactionManager).execute(st -> {
            StrategyEntity s = new StrategyEntity();
            s.setExternalUuid(UuidV7Generator.generate());
            s.setOwnerUser(owner);
            s.setSlug(slug);
            s.setName(slug + " Name");
            StrategyEntity savedS = strategyRepository.saveAndFlush(s);

            StrategyVersionEntity v = new StrategyVersionEntity();
            v.setExternalUuid(UuidV7Generator.generate());
            v.setStrategy(savedS);
            v.setCreatedBy(owner);
            v.setVersionSemver("1.0.0");
            v.setVersionNumber(1);
            v.setSpecSha256("a".repeat(64));
            v.setDslSpecJson("{\"instruments\":[\"BTCUSD\"]}");
            v.setLifecycleState(StrategyLifecycleState.PAPER_TRADING);
            v.setIsImmutable(Boolean.TRUE);
            v.setLockedAtUtc(Instant.now());
            return strategyVersionRepository.saveAndFlush(v);
        });
    }

    private PaperTradingSessionEntity createSession(
        UserEntity user, PortfolioEntity portfolio, StrategyVersionEntity sv, RiskConfigurationEntity rc
    ) {
        return new TransactionTemplate(transactionManager).execute(st -> {
            PaperTradingSessionEntity sess = new PaperTradingSessionEntity();
            sess.setExternalUuid(UuidV7Generator.generate());
            sess.setUser(user);
            sess.setPortfolio(portfolio);
            sess.setStrategyVersion(sv);
            sess.setRiskConfiguration(rc);
            sess.setSessionStatus(PaperSessionStatus.RUNNING);
            sess.setLeverage(new BigDecimal("2.0000"));
            sess.setRiskPerTradePct(new BigDecimal("0.5000"));
            sess.setConfigSnapshotJson("{\"remediation12\":true}");
            return sessionRepository.saveAndFlush(sess);
        });
    }

    private InstrumentEntity ensureInstrument(String sym, String name) {
        return new TransactionTemplate(transactionManager).execute(st -> instrumentRepository.findBySymbol(sym).orElseGet(() -> {
            InstrumentEntity inst = new InstrumentEntity();
            inst.setExternalUuid(UuidV7Generator.generate());
            inst.setSymbol(sym);
            inst.setAssetName(name);
            inst.setAssetClass(AssetClass.CRYPTO);
            inst.setIsSupported(Boolean.TRUE);
            return instrumentRepository.saveAndFlush(inst);
        }));
    }

    private ExchangeContractSpecEntity ensureContractSpec(
        ExchangeEntity exchange, InstrumentEntity instrument, String exSym, Instant effectiveFromUtc, boolean verified
    ) {
        return ensureContractSpec(exchange, instrument, exSym, "INR", effectiveFromUtc, verified);
    }

    private ExchangeContractSpecEntity ensureContractSpec(
        ExchangeEntity exchange, InstrumentEntity instrument, String exSym, String settlementCurrency, Instant effectiveFromUtc, boolean verified
    ) {
        return new TransactionTemplate(transactionManager).execute(st -> {
            List<ExchangeContractSpecEntity> existing = contractSpecRepository
                .findByExchange_IdAndInstrument_IdAndEffectiveToUtcIsNull(exchange.getId(), instrument.getId());
            for (ExchangeContractSpecEntity current : existing) {
                if (Boolean.TRUE.equals(current.getSpecVerified())
                    && current.getLotSize() != null
                    && current.getLotSize().compareTo(new BigDecimal("0.01")) <= 0
                    && current.getProductState() != null
                    && current.getTradingStatus() != null
                    && settlementCurrency.equalsIgnoreCase(current.getSettlementCurrency())) {
                    return current;
                }
                current.setEffectiveToUtc(effectiveFromUtc.minusSeconds(1));
                contractSpecRepository.saveAndFlush(current);
            }
            return createCustomContractSpec(exchange, instrument, exSym, settlementCurrency, effectiveFromUtc, null, "live", "operational");
        });
    }

    private ExchangeContractSpecEntity createCustomContractSpec(
        ExchangeEntity exchange,
        InstrumentEntity instrument,
        String exSym,
        String settlementCurrency,
        Instant effectiveFromUtc,
        Instant effectiveToUtc,
        String productState,
        String tradingStatus
    ) {
        return new TransactionTemplate(transactionManager).execute(st -> {
            ExchangeContractSpecEntity sp = new ExchangeContractSpecEntity();
            sp.setExternalUuid(UuidV7Generator.generate());
            sp.setExchange(exchange);
            sp.setInstrument(instrument);
            sp.setExchangeSymbol(exSym);
            sp.setExchangeProductId(switch (exSym.toUpperCase()) {
                case "BTCUSD" -> 27L;
                case "ETHUSD" -> 3136L;
                case "PAXGUSD" -> 123006L;
                default -> null;
            });
            sp.setContractType(ContractType.LINEAR);
            sp.setBaseCurrency(instrument.getSymbol().replace("USD", ""));
            sp.setQuoteCurrency("USD");
            sp.setPriceDenomination("USD");
            sp.setSettlementCurrency(settlementCurrency);
            sp.setFeeDenomination(settlementCurrency);
            sp.setFundingDenomination(settlementCurrency);
            sp.setContractMultiplier(BigDecimal.ONE);
            sp.setTickSize(new BigDecimal("0.50000000"));
            sp.setLotSize(new BigDecimal("0.001000000000"));
            sp.setMinOrderQty(new BigDecimal("0.001000000000"));
            sp.setInitialMarginRate(new BigDecimal("0.020000"));
            sp.setMaintenanceMarginRate(new BigDecimal("0.010000"));
            sp.setMaxExchangeLeverage(new BigDecimal("25.0000"));
            sp.setSupportedOrderTypesJson("[\"MARKET\",\"LIMIT\"]");
            sp.setSupportsConditionalStop(Boolean.TRUE);
            sp.setSupportsReduceOnly(Boolean.TRUE);
            sp.setSpecVerified(Boolean.TRUE);
            sp.setProductState(productState);
            sp.setTradingStatus(tradingStatus);
            sp.setEffectiveFromUtc(effectiveFromUtc);
            sp.setEffectiveToUtc(effectiveToUtc);
            return contractSpecRepository.saveAndFlush(sp);
        });
    }

    private static void authenticateUser(UserEntity user, List<String> authorities) {
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(
                user.getId(),
                "N/A",
                authorities.stream().map(SimpleGrantedAuthority::new).toList()
            )
        );
    }

    private static void waitUntilReadyAndProvision(int port) throws Exception {
        String adminUrl = "jdbc:mysql://127.0.0.1:" + port + "/?useSSL=false&allowPublicKeyRetrieval=true";
        long deadline = System.currentTimeMillis() + 30_000L;
        while (System.currentTimeMillis() < deadline) {
            try (Connection c = DriverManager.getConnection(adminUrl, "root", ""); Statement s = c.createStatement()) {
                s.execute("CREATE DATABASE IF NOT EXISTS " + DISPOSABLE_DB + " CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci");
                s.execute("CREATE USER IF NOT EXISTS 'algoforge_migrator'@'127.0.0.1' IDENTIFIED BY '" + disposableMigratorPassword + "'");
                s.execute("CREATE USER IF NOT EXISTS 'algoforge_migrator'@'localhost' IDENTIFIED BY '" + disposableMigratorPassword + "'");
                s.execute("CREATE USER IF NOT EXISTS 'algoforge_runtime'@'127.0.0.1' IDENTIFIED BY '" + disposableRuntimePassword + "'");
                s.execute("CREATE USER IF NOT EXISTS 'algoforge_runtime'@'localhost' IDENTIFIED BY '" + disposableRuntimePassword + "'");
                s.execute("GRANT ALL PRIVILEGES ON " + DISPOSABLE_DB + ".* TO 'algoforge_migrator'@'127.0.0.1'");
                s.execute("GRANT ALL PRIVILEGES ON " + DISPOSABLE_DB + ".* TO 'algoforge_migrator'@'localhost'");
                s.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON " + DISPOSABLE_DB + ".* TO 'algoforge_runtime'@'127.0.0.1'");
                s.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON " + DISPOSABLE_DB + ".* TO 'algoforge_runtime'@'localhost'");
                s.execute("FLUSH PRIVILEGES");
                return;
            } catch (Exception ex) {
                Thread.sleep(500);
            }
        }
        throw new IllegalStateException("Disposable MySQL failed to start.");
    }

    private static void cleanupDisposableMySql() {
        Process proc = mysqldProcess;
        if (proc != null && proc.isAlive()) {
            try (Connection c = DriverManager.getConnection("jdbc:mysql://127.0.0.1:" + ephemeralPort + "/?useSSL=false&allowPublicKeyRetrieval=true", "root", ""); Statement s = c.createStatement()) {
                s.execute("SHUTDOWN");
            } catch (Exception ignored) {
            }
            try {
                if (!proc.waitFor(15, TimeUnit.SECONDS)) proc.destroyForcibly();
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                proc.destroyForcibly();
            }
        }
        if (tempRoot != null) {
            try (var walk = Files.walk(tempRoot)) {
                walk.sorted(java.util.Comparator.reverseOrder()).forEach(p -> {
                    try { Files.deleteIfExists(p); } catch (IOException ignored) {}
                });
            } catch (IOException ignored) {}
        }
    }

    private static String generateEphemeralSecret(int byteLen) {
        byte[] buf = new byte[byteLen];
        new SecureRandom().nextBytes(buf);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(buf);
    }

    private static int allocateEphemeralPort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            socket.setReuseAddress(true);
            return socket.getLocalPort();
        }
    }
}
