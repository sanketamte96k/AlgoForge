package com.algoforge;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.entity.AuditLogEntity;
import com.algoforge.entity.ExchangeAccountEntity;
import com.algoforge.entity.ExchangeContractSpecEntity;
import com.algoforge.entity.ExchangeEntity;
import com.algoforge.entity.InstrumentEntity;
import com.algoforge.entity.PaperPositionEntity;
import com.algoforge.entity.PaperTradingSessionEntity;
import com.algoforge.entity.PortfolioBalanceEntity;
import com.algoforge.entity.PortfolioEntity;
import com.algoforge.entity.PortfolioTransactionEntity;
import com.algoforge.entity.PositionEntity;
import com.algoforge.entity.RiskConfigurationEntity;
import com.algoforge.entity.RiskProfileEntity;
import com.algoforge.entity.RoleEntity;
import com.algoforge.entity.StrategyDeploymentRecordEntity;
import com.algoforge.entity.StrategyEntity;
import com.algoforge.entity.StrategyVersionEntity;
import com.algoforge.entity.TradingSessionEntity;
import com.algoforge.entity.UnrealizedPnlSnapshotEntity;
import com.algoforge.entity.UserEntity;
import com.algoforge.entity.UserRoleEntity;
import com.algoforge.entity.UserRoleId;
import com.algoforge.enums.AccountStatus;
import com.algoforge.enums.AssetClass;
import com.algoforge.enums.ContractType;
import com.algoforge.enums.DeploymentStatus;
import com.algoforge.enums.DeploymentTargetMode;
import com.algoforge.enums.EnvironmentMode;
import com.algoforge.enums.ExchangeConnectionStatus;
import com.algoforge.enums.LivePositionStatus;
import com.algoforge.enums.LiveSessionStatus;
import com.algoforge.enums.PaperSessionStatus;
import com.algoforge.enums.PositionStatus;
import com.algoforge.enums.TradeSide;
import com.algoforge.enums.TradingMode;
import com.algoforge.repository.AuditLogRepository;
import com.algoforge.repository.ExchangeAccountRepository;
import com.algoforge.repository.ExchangeContractSpecRepository;
import com.algoforge.repository.ExchangeRepository;
import com.algoforge.repository.InstrumentRepository;
import com.algoforge.repository.PaperPositionRepository;
import com.algoforge.repository.PaperTradingSessionRepository;
import com.algoforge.repository.PortfolioBalanceRepository;
import com.algoforge.repository.PortfolioRepository;
import com.algoforge.repository.PortfolioTransactionRepository;
import com.algoforge.repository.PositionRepository;
import com.algoforge.repository.RiskConfigurationRepository;
import com.algoforge.repository.RiskProfileRepository;
import com.algoforge.repository.RoleRepository;
import com.algoforge.repository.StrategyDeploymentRecordRepository;
import com.algoforge.repository.StrategyRepository;
import com.algoforge.repository.StrategyVersionRepository;
import com.algoforge.repository.TradingSessionRepository;
import com.algoforge.repository.UnrealizedPnlSnapshotRepository;
import com.algoforge.repository.UserRepository;
import com.algoforge.repository.UserRoleRepository;
import com.algoforge.service.identity.RbacConstants;
import jakarta.servlet.Filter;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.TimeZone;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Isolated MySQL 8.0.46 verification of Phase 16.4.2.6 Portfolio &amp; Account Management Services
 * covering all 25 scenarios across PAPER/LIVE separation, ledger-derived balances, F-04 cursor
 * consistency, Option A ledger reversals, V11 append-only triggers, Asia/Kolkata 00:00 IST P&amp;L,
 * positions &amp; exposure, non-mutating reconciliation, concurrency locking, RBAC, and audit trails.
 */
@SpringBootTest(
    classes = AlgoForgeApplication.class,
    webEnvironment = SpringBootTest.WebEnvironment.MOCK
)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class PortfolioServiceIntegrationTest {

    private static final String DISPOSABLE_DB = "algoforge_disposable_port_test";

    private static Path tempRoot;
    private static int ephemeralPort;
    private static Process mysqldProcess;
    private static TimeZone previousDefaultTimeZone;

    private static String disposableRuntimePassword;
    private static String disposableMigratorPassword;
    private static String ephemeralJwtSecret;

    @Value("${algoforge.exchange.delta-india.enabled:true}")
    private boolean deltaIndiaEnabled;

    @Autowired private WebApplicationContext webApplicationContext;
    @Autowired @Qualifier("springSecurityFilterChain") private Filter springSecurityFilterChain;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private PasswordEncoder passwordEncoder;

    @Autowired private UserRepository userRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private UserRoleRepository userRoleRepository;
    @Autowired private InstrumentRepository instrumentRepository;
    @Autowired private ExchangeRepository exchangeRepository;
    @Autowired private ExchangeAccountRepository exchangeAccountRepository;
    @Autowired private PortfolioRepository portfolioRepository;
    @Autowired private PortfolioBalanceRepository balanceRepository;
    @Autowired private PortfolioTransactionRepository transactionRepository;
    @Autowired private StrategyRepository strategyRepository;
    @Autowired private StrategyVersionRepository strategyVersionRepository;
    @Autowired private RiskProfileRepository riskProfileRepository;
    @Autowired private RiskConfigurationRepository riskConfigurationRepository;
    @Autowired private StrategyDeploymentRecordRepository deploymentRepository;
    @Autowired private PaperTradingSessionRepository paperSessionRepository;
    @Autowired private PaperPositionRepository paperPositionRepository;
    @Autowired private TradingSessionRepository tradingSessionRepository;
    @Autowired private ExchangeContractSpecRepository contractSpecRepository;
    @Autowired private PositionRepository positionRepository;
    @Autowired private UnrealizedPnlSnapshotRepository unrealizedSnapshotRepository;
    @Autowired private AuditLogRepository auditLogRepository;

    private MockMvc mockMvc;

    @BeforeAll
    static void startDisposableMySql() throws Exception {
        previousDefaultTimeZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));

        disposableRuntimePassword = generateEphemeralSecret(24);
        disposableMigratorPassword = generateEphemeralSecret(24);
        ephemeralJwtSecret = generateEphemeralSecret(48);

        tempRoot = Files.createTempDirectory("algoforge-mysql-port-");
        Path mysqldExe = resolveMysqldExecutable();
        Path mysqlBasedir = mysqldExe.getParent().getParent();
        Path dataDir = tempRoot.resolve("mysql-data");
        Path logFile = tempRoot.resolve("mysqld-error.log");
        Files.createDirectories(dataDir);

        ephemeralPort = allocateEphemeralPort();

        ProcessBuilder initPb = new ProcessBuilder(
            mysqldExe.toString(),
            "--no-defaults",
            "--initialize-insecure",
            "--basedir=" + mysqlBasedir,
            "--datadir=" + dataDir
        );
        initPb.redirectErrorStream(true);
        initPb.redirectOutput(logFile.toFile());
        Process initProcess = initPb.start();
        if (!initProcess.waitFor(60, TimeUnit.SECONDS) || initProcess.exitValue() != 0) {
            throw new IllegalStateException("Failed to initialize disposable MySQL: " + readLogTail(logFile));
        }

        ProcessBuilder serverPb = new ProcessBuilder(
            mysqldExe.toString(),
            "--no-defaults",
            "--basedir=" + mysqlBasedir,
            "--datadir=" + dataDir,
            "--port=" + ephemeralPort,
            "--bind-address=127.0.0.1",
            "--log-bin-trust-function-creators=1",
            "--mysqlx=0"
        );
        serverPb.redirectErrorStream(true);
        serverPb.redirectOutput(logFile.toFile());
        mysqldProcess = serverPb.start();

        Runtime.getRuntime().addShutdownHook(new Thread(PortfolioServiceIntegrationTest::cleanupDisposableMySql));
        waitUntilReadyAndProvisionAccounts(ephemeralPort, logFile);
    }

    @AfterAll
    static void stopDisposableMySql() {
        try {
            cleanupDisposableMySql();
        } finally {
            if (previousDefaultTimeZone != null) {
                TimeZone.setDefault(previousDefaultTimeZone);
            }
        }
    }

    @DynamicPropertySource
    static void overrideProperties(DynamicPropertyRegistry registry) {
        String runtimeUrl = runtimeUrl();
        registry.add("spring.datasource.url", () -> runtimeUrl);
        registry.add("spring.datasource.username", () -> "algoforge_app");
        registry.add("spring.datasource.password", () -> disposableRuntimePassword);
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> "12");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
        registry.add("spring.flyway.enabled", () -> "true");
        registry.add("spring.flyway.url", () -> runtimeUrl);
        registry.add("spring.flyway.user", () -> "algoforge_migrator");
        registry.add("spring.flyway.password", () -> disposableMigratorPassword);
        registry.add("spring.flyway.schemas", () -> DISPOSABLE_DB);
        registry.add("spring.flyway.clean-disabled", () -> "true");
        registry.add("algoforge.exchange.delta-india.enabled", () -> "false");
        registry.add("algoforge.security.bcrypt-strength", () -> "10");
        registry.add("algoforge.security.jwt.signing-secret", () -> ephemeralJwtSecret);
        registry.add("algoforge.security.jwt.access-token-ttl-seconds", () -> "300");
        registry.add("algoforge.security.lockout.max-failed-attempts", () -> "5");
    }

    @BeforeEach
    void setupMvc() {
        SecurityContextHolder.clearContext();
        this.mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
            .addFilters(springSecurityFilterChain)
            .build();
    }

    @Test
    void shouldEnforceAllTwentyFivePortfolioAccountingPnlPositionReconciliationAndRbacGuarantees()
        throws Exception {

        // Confirm Delta Exchange remains strictly disabled
        assertFalse(deltaIndiaEnabled);

        String opAPass = "PortOpA!2026";
        String opBPass = "PortOpB!2026";
        String riskPass = "PortRisk!2026";
        String viewerPass = "PortViewer!2026";
        String adminPass = "PortAdmin!2026";

        UserEntity opA = createVerifiedUserWithRole("port_op_a", "port.a@algoforge.test", opAPass, RbacConstants.ROLE_OPERATOR);
        UserEntity opB = createVerifiedUserWithRole("port_op_b", "port.b@algoforge.test", opBPass, RbacConstants.ROLE_OPERATOR);
        createVerifiedUserWithRole("port_risk", "port.risk@algoforge.test", riskPass, RbacConstants.ROLE_RISK_OFFICER);
        createVerifiedUserWithRole("port_viewer", "port.viewer@algoforge.test", viewerPass, RbacConstants.ROLE_VIEWER);
        UserEntity admin = createVerifiedUserWithRole("port_admin", "port.admin@algoforge.test", adminPass, RbacConstants.ROLE_ADMIN);

        String opAJwt = loginJwt("port_op_a", opAPass);
        String opBJwt = loginJwt("port_op_b", opBPass);
        String riskJwt = loginJwt("port_risk", riskPass);
        String viewerJwt = loginJwt("port_viewer", viewerPass);
        String adminJwt = loginJwt("port_admin", adminPass);

        InstrumentEntity btc = ensureInstrument("BTCUSD", "Bitcoin Perpetual");
        InstrumentEntity eth = ensureInstrument("ETHUSD", "Ethereum Perpetual");
        ExchangeEntity delta = ensureExchange("DELTA_INDIA", "Delta Exchange India");
        ExchangeAccountEntity adminExchAcct = ensureExchangeAccount(admin, delta, "admin-live-delta");
        ExchangeAccountEntity opBExchAcct = ensureExchangeAccount(opB, delta, "opb-live-delta");

        // 1. Create PAPER portfolio -> succeeds, UUIDv7 exposed, numeric id never exposed
        MvcResult paperCreateRes = mockMvc.perform(post("/api/v1/portfolios")
                .header("Authorization", "Bearer " + opAJwt)
                .header("X-Correlation-Id", "corr-port-create-1")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"accountScope":"PAPER","portfolioName":"Alpha Paper USDT","reportingCurrency":"usdt"}
                    """))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.id").doesNotExist())
            .andExpect(jsonPath("$.data.accountScope").value("PAPER"))
            .andExpect(jsonPath("$.data.reportingCurrency").value("USDT"))
            .andExpect(jsonPath("$.data.active").value(true))
            .andExpect(jsonPath("$.data.deletionAllowed").value(true))
            .andReturn();
        String paperUuid = extractDataField(paperCreateRes, "externalUuid");

        // Duplicate PAPER portfolio name rejected (409)
        mockMvc.perform(post("/api/v1/portfolios")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"accountScope":"PAPER","portfolioName":"Alpha Paper USDT","reportingCurrency":"USDT"}
                    """))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("DUPLICATE_PORTFOLIO"));

        // 2 & 7. LIVE portfolio requires ADMIN/CREDENTIAL_MANAGE and owned ExchangeAccount
        mockMvc.perform(post("/api/v1/portfolios")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"accountScope":"LIVE","portfolioName":"OpA Live Forbidden","reportingCurrency":"USDT","exchangeAccountUuid":"%s"}
                    """.formatted(adminExchAcct.getExternalUuid())))
            .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/portfolios")
                .header("Authorization", "Bearer " + adminJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"accountScope":"LIVE","portfolioName":"Missing Exch Acct","reportingCurrency":"USDT"}
                    """))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.code").value("EXCHANGE_ACCOUNT_REQUIRED_FOR_LIVE"));

        mockMvc.perform(post("/api/v1/portfolios")
                .header("Authorization", "Bearer " + adminJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"accountScope":"LIVE","portfolioName":"Foreign Exch Acct","reportingCurrency":"USDT","exchangeAccountUuid":"%s"}
                    """.formatted(opBExchAcct.getExternalUuid())))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("EXCHANGE_ACCOUNT_OWNERSHIP_REQUIRED"));

        MvcResult liveCreateRes = mockMvc.perform(post("/api/v1/portfolios")
                .header("Authorization", "Bearer " + adminJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"accountScope":"LIVE","portfolioName":"Master Live USDT","reportingCurrency":"USDT","exchangeAccountUuid":"%s"}
                    """.formatted(adminExchAcct.getExternalUuid())))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.accountScope").value("LIVE"))
            .andExpect(jsonPath("$.data.exchangeAccountUuid").value(adminExchAcct.getExternalUuid().toString()))
            .andReturn();
        String liveUuid = extractDataField(liveCreateRes, "externalUuid");

        // 3 & 4 & 5. Ownership, bounded pagination, metadata edit, disable/activate, and disposable delete
        mockMvc.perform(get("/api/v1/portfolios/" + paperUuid)
                .header("Authorization", "Bearer " + opBJwt))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("PORTFOLIO_ACCESS_DENIED"));

        MvcResult tempPaperRes = mockMvc.perform(post("/api/v1/portfolios")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"accountScope":"PAPER","portfolioName":"Disposable Scratch Paper","reportingCurrency":"USDT"}
                    """))
            .andExpect(status().isCreated())
            .andReturn();
        String tempPaperUuid = extractDataField(tempPaperRes, "externalUuid");

        mockMvc.perform(put("/api/v1/portfolios/" + tempPaperUuid)
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"portfolioName":"Renamed Scratch Paper"}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.portfolioName").value("Renamed Scratch Paper"));

        mockMvc.perform(post("/api/v1/portfolios/" + tempPaperUuid + "/disable")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"reason":"Temporarily pause scratch account"}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.active").value(false));

        mockMvc.perform(post("/api/v1/portfolios/" + tempPaperUuid + "/activate")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"reason":"Reactivate scratch account"}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.active").value(true));

        // Destructive portfolio deletion is forbidden even when empty; disable instead
        mockMvc.perform(delete("/api/v1/portfolios/" + tempPaperUuid)
                .header("Authorization", "Bearer " + opAJwt))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.code").value("PORTFOLIO_DESTRUCTIVE_DELETE_FORBIDDEN"));

        // Bounded pagination clamped to max 100
        mockMvc.perform(get("/api/v1/portfolios?page=0&size=250")
                .header("Authorization", "Bearer " + opAJwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.size").value(100));

        // 6. Strict PAPER vs LIVE scope & reference isolation
        mockMvc.perform(post("/api/v1/portfolios/" + paperUuid + "/transactions")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "expectedScope":"LIVE",
                      "idempotencyKey":"cross-scope-1",
                      "entryType":"DEPOSIT",
                      "settlementCurrency":"USDT",
                      "signedAmountSettlement":"100.00000000"
                    }
                    """))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.code").value("CROSS_SCOPE_MUTATION_FORBIDDEN"));

        mockMvc.perform(post("/api/v1/portfolios/" + paperUuid + "/transactions")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "expectedScope":"PAPER",
                      "idempotencyKey":"cross-ref-paper-1",
                      "entryType":"REALIZED_GROSS_PNL",
                      "settlementCurrency":"USDT",
                      "signedAmountSettlement":"10.00000000",
                      "referenceEntityType":"ORDER",
                      "referenceEntityId":99
                    }
                    """))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.code").value("CROSS_SCOPE_REFERENCE_FORBIDDEN"));

        // Default ADMIN lacks LIVE_EXECUTION_CONTROL (unassigned by default in V12) -> 403 on LIVE ledger posting
        mockMvc.perform(post("/api/v1/portfolios/" + liveUuid + "/transactions")
                .header("Authorization", "Bearer " + adminJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "expectedScope":"LIVE",
                      "idempotencyKey":"live-denied-default-admin",
                      "entryType":"DEPOSIT",
                      "settlementCurrency":"USDT",
                      "signedAmountSettlement":"100.00000000"
                    }
                    """))
            .andExpect(status().isForbidden());

        // 8, 9, 10, 17. Ledger posting, BigDecimal scale, zero-fee allowance, margin rules, & F-04 cursor sync
        MvcResult depositRes = mockMvc.perform(post("/api/v1/portfolios/" + paperUuid + "/transactions")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "expectedScope":"PAPER",
                      "idempotencyKey":"paper-dep-1",
                      "entryType":"DEPOSIT",
                      "settlementCurrency":"USDT",
                      "signedAmountSettlement":"10000.12345678",
                      "fxRateToReporting":"1.0000000000",
                      "occurredAtUtc":"2026-06-09T10:00:00Z"
                    }
                    """))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.countsTowardTradingPnl").value(false))
            .andExpect(jsonPath("$.data.cashBalanceAfter").value(10000.12345678))
            .andReturn();
        String depositTxUuid = extractDataField(depositRes, "externalUuid");

        // Deletion now blocked once financial ledger records exist
        mockMvc.perform(delete("/api/v1/portfolios/" + paperUuid)
                .header("Authorization", "Bearer " + opAJwt))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.code").value("IMMUTABLE_FINANCIAL_HISTORY"));

        // Zero-amount FEE allowed (e.g., maker rebate 0), zero DEPOSIT rejected
        mockMvc.perform(post("/api/v1/portfolios/" + paperUuid + "/transactions")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "expectedScope":"PAPER",
                      "idempotencyKey":"paper-zero-fee",
                      "entryType":"FEE",
                      "settlementCurrency":"USDT",
                      "signedAmountSettlement":"0.00000000",
                      "occurredAtUtc":"2026-06-09T11:00:00Z"
                    }
                    """))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.countsTowardTradingPnl").value(true));

        mockMvc.perform(post("/api/v1/portfolios/" + paperUuid + "/transactions")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "expectedScope":"PAPER",
                      "idempotencyKey":"paper-zero-dep",
                      "entryType":"DEPOSIT",
                      "settlementCurrency":"USDT",
                      "signedAmountSettlement":"0.00000000"
                    }
                    """))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.code").value("INVALID_LEDGER_ENTRY_SEMANTICS"));

        // Insufficient available balance on WITHDRAWAL & negative locked margin rejected
        mockMvc.perform(post("/api/v1/portfolios/" + paperUuid + "/transactions")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "expectedScope":"PAPER",
                      "idempotencyKey":"paper-overdraw",
                      "entryType":"WITHDRAWAL",
                      "settlementCurrency":"USDT",
                      "signedAmountSettlement":"-25000.00000000"
                    }
                    """))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.code").value("INSUFFICIENT_AVAILABLE_BALANCE"));

        mockMvc.perform(post("/api/v1/portfolios/" + paperUuid + "/transactions")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "expectedScope":"PAPER",
                      "idempotencyKey":"paper-neg-margin",
                      "entryType":"MARGIN_RELEASE",
                      "settlementCurrency":"USDT",
                      "signedAmountSettlement":"0.00000000",
                      "marginDeltaSettlement":"-500.00000000"
                    }
                    """))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.code").value("INVALID_MARGIN_STATE"));

        // Margin lock of 2500.00000000 succeeds
        mockMvc.perform(post("/api/v1/portfolios/" + paperUuid + "/transactions")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "expectedScope":"PAPER",
                      "idempotencyKey":"paper-margin-lock-1",
                      "entryType":"MARGIN_LOCK",
                      "settlementCurrency":"USDT",
                      "signedAmountSettlement":"0.00000000",
                      "marginDeltaSettlement":"2500.00000000",
                      "occurredAtUtc":"2026-06-09T12:00:00Z"
                    }
                    """))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.lockedMarginAfter").value(2500.0))
            .andExpect(jsonPath("$.data.availableBalanceAfter").value(7500.12345678));

        // 11. Capital allocations bounded to <= 100.0000% & <= totalEquityCurrency
        mockMvc.perform(put("/api/v1/portfolios/" + paperUuid + "/allocations")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "instrumentUuid":"%s",
                      "targetWeightPct":"60.0000",
                      "allocatedCapitalReporting":"6000.00000000"
                    }
                    """.formatted(btc.getExternalUuid())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.instrumentSymbol").value("BTCUSD"));

        mockMvc.perform(put("/api/v1/portfolios/" + paperUuid + "/allocations")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "instrumentUuid":"%s",
                      "targetWeightPct":"45.0000",
                      "allocatedCapitalReporting":"3000.00000000"
                    }
                    """.formatted(eth.getExternalUuid())))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.code").value("ALLOCATION_WEIGHT_EXCEEDED"));

        // Foreign user (even RISK_OFFICER) denied mutating another user's allocations
        mockMvc.perform(put("/api/v1/portfolios/" + paperUuid + "/allocations")
                .header("Authorization", "Bearer " + riskJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "instrumentUuid":"%s",
                      "targetWeightPct":"30.0000",
                      "allocatedCapitalReporting":"2000.00000000"
                    }
                    """.formatted(eth.getExternalUuid())))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("PORTFOLIO_OWNERSHIP_REQUIRED"));

        mockMvc.perform(put("/api/v1/portfolios/" + paperUuid + "/allocations")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "instrumentUuid":"%s",
                      "targetWeightPct":"30.0000",
                      "allocatedCapitalReporting":"5000.00000000"
                    }
                    """.formatted(eth.getExternalUuid())))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.code").value("ALLOCATED_CAPITAL_EXCEEDS_EQUITY"));

        // 12, 13, 14, 17. Append-only V11 triggers + Option A reversal + RBAC + F-04 cursor
        // Create extra deposit to reverse cleanly
        MvcResult revTargetRes = mockMvc.perform(post("/api/v1/portfolios/" + paperUuid + "/transactions")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "expectedScope":"PAPER",
                      "idempotencyKey":"paper-dep-reverse-me",
                      "entryType":"DEPOSIT",
                      "settlementCurrency":"USDT",
                      "signedAmountSettlement":"500.00000000",
                      "occurredAtUtc":"2026-06-09T12:30:00Z"
                    }
                    """))
            .andExpect(status().isCreated())
            .andReturn();
        String revTargetTxUuid = extractDataField(revTargetRes, "externalUuid");

        // Direct SQL UPDATE & DELETE on portfolio_transactions blocked by V11 triggers via CRUD algoforge_app
        PortfolioTransactionEntity persistedTx = transactionRepository
            .findByExternalUuid(UUID.fromString(revTargetTxUuid)).orElseThrow();
        try (Connection appConn = DriverManager.getConnection(runtimeUrl(), "algoforge_app", disposableRuntimePassword);
             Statement stmt = appConn.createStatement()) {
            SQLException updEx = assertThrows(
                SQLException.class,
                () -> stmt.executeUpdate("UPDATE portfolio_transactions SET signed_amount_settlement = 999 WHERE id = " + persistedTx.getId())
            );
            assertEquals("45000", updEx.getSQLState());

            SQLException delEx = assertThrows(
                SQLException.class,
                () -> stmt.executeUpdate("DELETE FROM portfolio_transactions WHERE id = " + persistedTx.getId())
            );
            assertEquals("45000", delEx.getSQLState());
        }

        // Operator denied LEDGER_REVERSAL
        mockMvc.perform(post("/api/v1/portfolios/transactions/" + revTargetTxUuid + "/reverse")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"idempotencyKey":"op-rev-denied","reason":"Operator unauthorized reversal"}
                    """))
            .andExpect(status().isForbidden());

        // ADMIN executes compensating CORRECTION_REVERSAL
        MvcResult reversalRes = mockMvc.perform(post("/api/v1/portfolios/transactions/" + revTargetTxUuid + "/reverse")
                .header("Authorization", "Bearer " + adminJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"idempotencyKey":"admin-rev-1","reason":"Duplicate manual deposit reversal"}
                    """))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.entryType").value("CORRECTION_REVERSAL"))
            .andExpect(jsonPath("$.data.reversedEntryType").value("DEPOSIT"))
            .andExpect(jsonPath("$.data.reversalOfTxUuid").value(revTargetTxUuid))
            .andExpect(jsonPath("$.data.signedAmountSettlement").value(-500.0))
            .andReturn();
        String reversalTxUuid = extractDataField(reversalRes, "externalUuid");

        // Chained reversal rejected (422) & duplicate reversal rejected (409)
        mockMvc.perform(post("/api/v1/portfolios/transactions/" + reversalTxUuid + "/reverse")
                .header("Authorization", "Bearer " + adminJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"idempotencyKey":"chain-rev-block","reason":"Cannot reverse reversal"}
                    """))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.code").value("CHAINED_REVERSAL_FORBIDDEN"));

        mockMvc.perform(post("/api/v1/portfolios/transactions/" + revTargetTxUuid + "/reverse")
                .header("Authorization", "Bearer " + adminJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"idempotencyKey":"dup-rev-block","reason":"Already reversed"}
                    """))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("DUPLICATE_REVERSAL"));

        // Verify F-04 last_reconciled_tx_id matches reversalTx PK atomically
        PortfolioEntity paperPortfolio = portfolioRepository.findByExternalUuid(UUID.fromString(paperUuid)).orElseThrow();
        PortfolioTransactionEntity reversalEntity = transactionRepository.findByExternalUuid(UUID.fromString(reversalTxUuid)).orElseThrow();
        PortfolioBalanceEntity cachedBalanceAfterRev = balanceRepository
            .findByPortfolio_IdAndCurrency(paperPortfolio.getId(), "USDT").orElseThrow();
        assertEquals(reversalEntity.getId(), cachedBalanceAfterRev.getLastReconciledTxId());
        assertEquals(0, new BigDecimal("10000.12345678").compareTo(cachedBalanceAfterRev.getCashBalance()));

        // 15 & 16. Concurrency locking under 6 simultaneous deposits (PESSIMISTIC_WRITE serialization)
        int concurrentThreads = 6;
        ExecutorService pool = Executors.newFixedThreadPool(concurrentThreads);
        CountDownLatch readyLatch = new CountDownLatch(concurrentThreads);
        CountDownLatch startLatch = new CountDownLatch(1);
        List<Future<Integer>> futures = new ArrayList<>();
        for (int i = 0; i < concurrentThreads; i++) {
            final int idx = i;
            Callable<Integer> task = () -> {
                readyLatch.countDown();
                startLatch.await(10, TimeUnit.SECONDS);
                return mockMvc.perform(post("/api/v1/portfolios/" + paperUuid + "/transactions")
                        .header("Authorization", "Bearer " + opAJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {
                              "expectedScope":"PAPER",
                              "idempotencyKey":"concurrent-dep-%d",
                              "entryType":"DEPOSIT",
                              "settlementCurrency":"USDT",
                              "signedAmountSettlement":"100.00000000",
                              "occurredAtUtc":"2026-06-09T13:00:0%dZ"
                            }
                            """.formatted(idx, idx)))
                    .andReturn()
                    .getResponse()
                    .getStatus();
            };
            futures.add(pool.submit(task));
        }
        assertTrue(readyLatch.await(10, TimeUnit.SECONDS));
        startLatch.countDown();
        for (Future<Integer> future : futures) {
            assertEquals(201, future.get(20, TimeUnit.SECONDS));
        }
        pool.shutdown();

        mockMvc.perform(get("/api/v1/portfolios/" + paperUuid + "/balance?currency=USDT")
                .header("Authorization", "Bearer " + opAJwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.cashBalance").value(10600.12345678))
            .andExpect(jsonPath("$.data.reconciledWithLedger").value(true));

        // 18, 19, 20. Phase 16.2 IST 00:00:00 Asia/Kolkata DailyNetPnl boundary & Unrealized delta
        // Setup minimal strategy/paper position & live position fixtures for Scenarios 18-22
        RiskProfileEntity rp = new RiskProfileEntity();
        rp.setUser(opA);
        rp.setProfileCode("DEFAULT_PAPER");
        rp.setProfileName("Default Paper Risk");
        rp.setTradingMode(TradingMode.PAPER);
        rp.setIsDefault(Boolean.TRUE);
        rp = riskProfileRepository.saveAndFlush(rp);

        RiskConfigurationEntity rc = new RiskConfigurationEntity();
        rc.setRiskProfile(rp);
        rc.setUpdatedByUser(opA);
        rc.setConfigVersion(1);
        rc.setRiskPerTradePct(new BigDecimal("1.0000"));
        rc.setMaxLeverage(new BigDecimal("10.0000"));
        rc.setDailyLossLimitPct(new BigDecimal("5.0000"));
        rc.setEmergencyLossLimitPct(new BigDecimal("10.0000"));
        rc.setMaxPortfolioDrawdownPct(new BigDecimal("15.0000"));
        rc.setMaxMarginUtilizationPct(new BigDecimal("70.0000"));
        rc.setMinLiquidationBufferPct(new BigDecimal("5.0000"));
        rc.setMaxCorrelatedExposurePct(new BigDecimal("40.0000"));
        rc = riskConfigurationRepository.saveAndFlush(rc);

        StrategyEntity strat = new StrategyEntity();
        strat.setOwnerUser(opA);
        strat.setSlug("port-fixture-strat");
        strat.setName("Portfolio Fixture Strategy");
        strat = strategyRepository.saveAndFlush(strat);

        StrategyVersionEntity ver = new StrategyVersionEntity();
        ver.setStrategy(strat);
        ver.setCreatedBy(opA);
        ver.setVersionSemver("1.0.0");
        ver.setVersionNumber(1);
        ver.setSpecSha256("a".repeat(64));
        ver.setDslSpecJson("{\"name\":\"fixture\"}");
        ver = strategyVersionRepository.saveAndFlush(ver);

        PaperTradingSessionEntity pts = new PaperTradingSessionEntity();
        pts.setUser(opA);
        pts.setStrategyVersion(ver);
        pts.setRiskConfiguration(rc);
        pts.setPortfolio(paperPortfolio);
        pts.setSessionStatus(PaperSessionStatus.RUNNING);
        pts.setLeverage(new BigDecimal("5.0000"));
        pts.setRiskPerTradePct(new BigDecimal("1.0000"));
        pts.setStartedAtUtc(Instant.parse("2026-06-09T09:00:00Z"));
        pts = paperSessionRepository.saveAndFlush(pts);

        PaperPositionEntity pPos = new PaperPositionEntity();
        pPos.setPaperTradingSession(pts);
        pPos.setStrategyVersion(ver);
        pPos.setInstrument(btc);
        pPos.setPortfolio(paperPortfolio);
        pPos.setDirection(TradeSide.LONG);
        pPos.setStatus(PositionStatus.OPEN);
        pPos.setSettlementCurrency("USDT");
        pPos.setQuantity(new BigDecimal("1.500000000000"));
        pPos.setEntryPrice(new BigDecimal("60000.00000000"));
        pPos.setMarkPrice(new BigDecimal("61000.00000000"));
        pPos.setLeverage(new BigDecimal("5.0000"));
        pPos.setRealizedGrossPnl(new BigDecimal("120.00000000"));
        pPos.setUnrealizedGrossPnl(new BigDecimal("1500.00000000"));
        pPos.setPostedFees(new BigDecimal("12.50000000"));
        pPos.setPostedFundingSigned(new BigDecimal("4.25000000"));
        pPos.setNetPnlCumulative(new BigDecimal("111.75000000"));
        pPos.setOpenedAtUtc(Instant.parse("2026-06-09T10:00:00Z"));
        pPos = paperPositionRepository.saveAndFlush(pPos);

        // SOD snapshot before 2026-06-10 00:00:00 IST (2026-06-09T18:30:00Z)
        UnrealizedPnlSnapshotEntity sodSnap = new UnrealizedPnlSnapshotEntity();
        sodSnap.setPortfolio(paperPortfolio);
        sodSnap.setInstrument(btc);
        sodSnap.setPaperPosition(pPos);
        sodSnap.setSettlementCurrency("USDT");
        sodSnap.setMarkPrice(new BigDecimal("60200.00000000"));
        sodSnap.setUnrealizedGrossPnl(new BigDecimal("300.00000000"));
        sodSnap.setUnrealizedNetDisplay(new BigDecimal("300.00000000"));
        sodSnap.setCapturedAtUtc(Instant.parse("2026-06-09T18:20:00Z"));
        unrealizedSnapshotRepository.saveAndFlush(sodSnap);

        // EOD snapshot inside 2026-06-10 IST
        UnrealizedPnlSnapshotEntity eodSnap = new UnrealizedPnlSnapshotEntity();
        eodSnap.setPortfolio(paperPortfolio);
        eodSnap.setInstrument(btc);
        eodSnap.setPaperPosition(pPos);
        eodSnap.setSettlementCurrency("USDT");
        eodSnap.setMarkPrice(new BigDecimal("61000.00000000"));
        eodSnap.setUnrealizedGrossPnl(new BigDecimal("1050.00000000"));
        eodSnap.setUnrealizedNetDisplay(new BigDecimal("1050.00000000"));
        eodSnap.setCapturedAtUtc(Instant.parse("2026-06-10T10:00:00Z"));
        unrealizedSnapshotRepository.saveAndFlush(eodSnap);

        // Exact IST midnight boundary events:
        // 2026-06-09T18:29:59Z -> belongs to 2026-06-09 IST (NOT 2026-06-10 IST)
        mockMvc.perform(post("/api/v1/portfolios/" + paperUuid + "/transactions")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "expectedScope":"PAPER",
                      "idempotencyKey":"ist-prev-day-1s",
                      "entryType":"REALIZED_GROSS_PNL",
                      "settlementCurrency":"USDT",
                      "signedAmountSettlement":"999.00000000",
                      "occurredAtUtc":"2026-06-09T18:29:59Z"
                    }
                    """))
            .andExpect(status().isCreated());

        // Events inside 2026-06-10 IST: [2026-06-09T18:30:00Z, 2026-06-10T18:30:00Z)
        mockMvc.perform(post("/api/v1/portfolios/" + paperUuid + "/transactions")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "expectedScope":"PAPER",
                      "idempotencyKey":"ist-day10-rgp",
                      "entryType":"REALIZED_GROSS_PNL",
                      "settlementCurrency":"USDT",
                      "signedAmountSettlement":"200.00000000",
                      "occurredAtUtc":"2026-06-09T18:30:00Z"
                    }
                    """))
            .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/portfolios/" + paperUuid + "/transactions")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "expectedScope":"PAPER",
                      "idempotencyKey":"ist-day10-fee",
                      "entryType":"FEE",
                      "settlementCurrency":"USDT",
                      "signedAmountSettlement":"-15.00000000",
                      "occurredAtUtc":"2026-06-10T05:00:00Z"
                    }
                    """))
            .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/portfolios/" + paperUuid + "/transactions")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "expectedScope":"PAPER",
                      "idempotencyKey":"ist-day10-fund",
                      "entryType":"FUNDING",
                      "settlementCurrency":"USDT",
                      "signedAmountSettlement":"5.50000000",
                      "occurredAtUtc":"2026-06-10T08:00:00Z"
                    }
                    """))
            .andExpect(status().isCreated());

        // Deposit inside 2026-06-10 IST must be EXCLUDED from dailyNetPnl!
        mockMvc.perform(post("/api/v1/portfolios/" + paperUuid + "/transactions")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "expectedScope":"PAPER",
                      "idempotencyKey":"ist-day10-dep-excl",
                      "entryType":"DEPOSIT",
                      "settlementCurrency":"USDT",
                      "signedAmountSettlement":"5000.00000000",
                      "occurredAtUtc":"2026-06-10T09:00:00Z"
                    }
                    """))
            .andExpect(status().isCreated());

        // Verify DailyNetPnl for 2026-06-10 IST:
        // RealizedGross = 200
        // UE_Delta = 1050 - 300 = 750
        // PostedTradingFees = 15
        // PostedFundingSigned = +5.50
        // DailyNetPnl = 200 + 750 - 15 + 5.50 = 940.50 (capital flow 5000 excluded!)
        mockMvc.perform(get("/api/v1/portfolios/" + paperUuid + "/pnl/daily?istDate=2026-06-10&currency=USDT")
                .header("Authorization", "Bearer " + opAJwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.tradingDayTimezone").value("Asia/Kolkata"))
            .andExpect(jsonPath("$.data.windowStartUtc").value("2026-06-09T18:30:00Z"))
            .andExpect(jsonPath("$.data.windowEndExclusiveUtc").value("2026-06-10T18:30:00Z"))
            .andExpect(jsonPath("$.data.realizedGrossPnl").value(200.0))
            .andExpect(jsonPath("$.data.unrealizedGrossSod").value(300.0))
            .andExpect(jsonPath("$.data.unrealizedGrossEod").value(1050.0))
            .andExpect(jsonPath("$.data.unrealizedGrossDelta").value(750.0))
            .andExpect(jsonPath("$.data.postedTradingFees").value(15.0))
            .andExpect(jsonPath("$.data.postedFundingSigned").value(5.5))
            .andExpect(jsonPath("$.data.dailyNetPnl").value(940.5))
            .andExpect(jsonPath("$.data.netCapitalFlowsExcluded").value(5000.0));

        // 21 & 22. Read-side positions & exposure summary separated cleanly across PAPER vs LIVE
        mockMvc.perform(get("/api/v1/portfolios/" + paperUuid + "/positions?openOnly=true")
                .header("Authorization", "Bearer " + opAJwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.items[0].accountScope").value("PAPER"))
            .andExpect(jsonPath("$.data.items[0].instrumentSymbol").value("BTCUSD"));

        mockMvc.perform(get("/api/v1/portfolios/" + paperUuid + "/exposure?expectedScope=PAPER")
                .header("Authorization", "Bearer " + opAJwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.positionSource").value("paper_positions"))
            .andExpect(jsonPath("$.data.openPositionCount").value(1))
            .andExpect(jsonPath("$.data.totalGrossNotionalExposure").value(91500.0))
            .andExpect(jsonPath("$.data.marginAccuracyNote").value("SIMULATED_PAPER_EXPOSURE"));

        // Cross-scope query on LIVE vs PAPER position endpoints fails cleanly
        mockMvc.perform(get("/api/v1/portfolios/" + paperUuid + "/exposure?expectedScope=LIVE")
                .header("Authorization", "Bearer " + opAJwt))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.code").value("CROSS_SCOPE_MUTATION_FORBIDDEN"));

        // Live position fixture & LIVE exposure check
        PortfolioEntity livePortfolio = portfolioRepository.findByExternalUuid(UUID.fromString(liveUuid)).orElseThrow();
        RiskProfileEntity liveRp = new RiskProfileEntity();
        liveRp.setUser(admin);
        liveRp.setProfileCode("DEFAULT_LIVE");
        liveRp.setProfileName("Default Live Risk");
        liveRp.setTradingMode(TradingMode.LIVE);
        liveRp = riskProfileRepository.saveAndFlush(liveRp);

        RiskConfigurationEntity liveRc = new RiskConfigurationEntity();
        liveRc.setRiskProfile(liveRp);
        liveRc.setUpdatedByUser(admin);
        liveRc.setConfigVersion(1);
        liveRc.setRiskPerTradePct(new BigDecimal("1.0000"));
        liveRc.setMaxLeverage(new BigDecimal("5.0000"));
        liveRc.setDailyLossLimitPct(new BigDecimal("3.0000"));
        liveRc.setEmergencyLossLimitPct(new BigDecimal("6.0000"));
        liveRc.setMaxPortfolioDrawdownPct(new BigDecimal("10.0000"));
        liveRc.setMaxMarginUtilizationPct(new BigDecimal("60.0000"));
        liveRc.setMinLiquidationBufferPct(new BigDecimal("10.0000"));
        liveRc.setMaxCorrelatedExposurePct(new BigDecimal("30.0000"));
        liveRc = riskConfigurationRepository.saveAndFlush(liveRc);

        StrategyDeploymentRecordEntity depRec = new StrategyDeploymentRecordEntity();
        depRec.setStrategyVersion(ver);
        depRec.setRequestedBy(admin);
        depRec.setApprovedBy(admin);
        depRec.setExchangeAccount(adminExchAcct);
        depRec.setTargetMode(DeploymentTargetMode.LIVE);
        depRec.setDeploymentStatus(DeploymentStatus.ACTIVE);
        depRec.setApprovedAtUtc(Instant.parse("2026-06-09T09:00:00Z"));
        depRec = deploymentRepository.saveAndFlush(depRec);

        TradingSessionEntity ts = new TradingSessionEntity();
        ts.setUser(admin);
        ts.setStrategyVersion(ver);
        ts.setExchangeAccount(adminExchAcct);
        ts.setRiskConfiguration(liveRc);
        ts.setPortfolio(livePortfolio);
        ts.setStrategyDeploymentRecord(depRec);
        ts.setSessionStatus(LiveSessionStatus.ACTIVE);
        ts = tradingSessionRepository.saveAndFlush(ts);

        ExchangeContractSpecEntity spec = new ExchangeContractSpecEntity();
        spec.setExchange(delta);
        spec.setInstrument(btc);
        spec.setExchangeSymbol("BTCUSD");
        spec.setContractType(ContractType.LINEAR);
        spec.setBaseCurrency("BTC");
        spec.setQuoteCurrency("USD");
        spec.setPriceDenomination("USD");
        spec.setSettlementCurrency("USDT");
        spec.setFeeDenomination("USDT");
        spec.setFundingDenomination("USDT");
        spec.setContractMultiplier(new BigDecimal("0.001000000000"));
        spec.setTickSize(new BigDecimal("0.50000000"));
        spec.setLotSize(new BigDecimal("1.000000000000"));
        spec.setMinOrderQty(new BigDecimal("1.000000000000"));
        spec.setInitialMarginRate(new BigDecimal("0.020000"));
        spec.setMaintenanceMarginRate(new BigDecimal("0.010000"));
        spec.setMaxExchangeLeverage(new BigDecimal("50.0000"));
        spec.setSupportedOrderTypesJson("[\"MARKET\",\"LIMIT\"]");
        spec.setSupportsConditionalStop(Boolean.TRUE);
        spec.setSupportsReduceOnly(Boolean.TRUE);
        spec.setEffectiveFromUtc(Instant.parse("2026-01-01T00:00:00Z"));
        spec = contractSpecRepository.saveAndFlush(spec);

        PositionEntity livePos = new PositionEntity();
        livePos.setTradingSession(ts);
        livePos.setStrategyVersion(ver);
        livePos.setExchangeAccount(adminExchAcct);
        livePos.setInstrument(btc);
        livePos.setPortfolio(livePortfolio);
        livePos.setExchangeContractSpec(spec);
        livePos.setDirection(TradeSide.SHORT);
        livePos.setStatus(LivePositionStatus.OPEN);
        livePos.setContractType(ContractType.LINEAR);
        livePos.setSettlementCurrency("USDT");
        livePos.setContractMultiplier(new BigDecimal("0.001000000000"));
        livePos.setOpenQuantity(new BigDecimal("100.000000000000"));
        livePos.setAvgEntryPrice(new BigDecimal("60000.00000000"));
        livePos.setCurrentMarkPrice(new BigDecimal("59000.00000000"));
        livePos.setEffectiveLeverage(new BigDecimal("4.0000"));
        livePos.setOpenedAtUtc(Instant.parse("2026-06-09T10:00:00Z"));
        positionRepository.saveAndFlush(livePos);

        mockMvc.perform(get("/api/v1/portfolios/" + liveUuid + "/exposure?expectedScope=LIVE")
                .header("Authorization", "Bearer " + adminJwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.positionSource").value("positions"))
            .andExpect(jsonPath("$.data.openPositionCount").value(1))
            .andExpect(jsonPath("$.data.totalGrossNotionalExposure").value(5900.0))
            .andExpect(jsonPath("$.data.totalNetSignedExposure").value(-5900.0));

        // 23. Non-mutating reconciliation: clean pass then detect injected balance discrepancy without silent rewrite
        mockMvc.perform(post("/api/v1/portfolios/" + paperUuid + "/reconcile?currency=USDT")
                .header("Authorization", "Bearer " + opAJwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.balanced").value(true))
            .andExpect(jsonPath("$.data.cursorSynced").value(true));

        try (Connection appConn = DriverManager.getConnection(runtimeUrl(), "algoforge_app", disposableRuntimePassword);
             Statement stmt = appConn.createStatement()) {
            stmt.executeUpdate(
                "UPDATE portfolio_balances SET cash_balance = cash_balance + 123.45000000 WHERE portfolio_id = "
                    + paperPortfolio.getId() + " AND currency = 'USDT'"
            );
        }

        mockMvc.perform(post("/api/v1/portfolios/" + paperUuid + "/reconcile?currency=USDT")
                .header("Authorization", "Bearer " + opAJwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.balanced").value(false))
            .andExpect(jsonPath("$.data.cashDiscrepancy").value(123.45));

        // Verify reconciliation did NOT silently alter cash_balance
        PortfolioBalanceEntity unchangedAfterReconcile = balanceRepository
            .findByPortfolio_IdAndCurrency(paperPortfolio.getId(), "USDT").orElseThrow();
        assertEquals(0, new BigDecimal("16913.07345678").compareTo(unchangedAfterReconcile.getCashBalance()));

        // 24. RBAC matrix enforcement: VIEWER owns-only read (no AUDIT_READ), RISK_OFFICER oversight read + denied ledger posting
        mockMvc.perform(get("/api/v1/portfolios")
                .header("Authorization", "Bearer " + viewerJwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.items.length()").value(0));

        mockMvc.perform(get("/api/v1/portfolios/" + paperUuid)
                .header("Authorization", "Bearer " + viewerJwt))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("PORTFOLIO_ACCESS_DENIED"));

        mockMvc.perform(get("/api/v1/portfolios/" + paperUuid)
                .header("Authorization", "Bearer " + riskJwt))
            .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/portfolios")
                .header("Authorization", "Bearer " + viewerJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"accountScope":"PAPER","portfolioName":"Viewer Forbidden","reportingCurrency":"USDT"}
                    """))
            .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/portfolios/" + paperUuid + "/transactions")
                .header("Authorization", "Bearer " + riskJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "expectedScope":"PAPER",
                      "idempotencyKey":"risk-no-ledger",
                      "entryType":"DEPOSIT",
                      "settlementCurrency":"USDT",
                      "signedAmountSettlement":"10.00000000"
                    }
                    """))
            .andExpect(status().isForbidden());

        // 25. Sanitized audit trail check across portfolio operations (zero raw secrets/tokens)
        List<AuditLogEntity> audits = auditLogRepository.findAll();
        assertTrue(audits.stream().anyMatch(a -> "PORTFOLIO_CREATED".equals(a.getEventType())));
        assertTrue(audits.stream().anyMatch(a -> "PORTFOLIO_LEDGER_TX_POSTED".equals(a.getEventType())));
        assertTrue(audits.stream().anyMatch(a -> "PORTFOLIO_TRANSACTION_REVERSED".equals(a.getEventType())));
        assertTrue(audits.stream().anyMatch(a -> "CAPITAL_ALLOCATION_UPDATED".equals(a.getEventType())));
        assertTrue(audits.stream().anyMatch(a -> "RECONCILIATION_EXECUTED".equals(a.getEventType())));
        assertTrue(audits.stream().anyMatch(a -> "RECONCILIATION_DISCREPANCY_DETECTED".equals(a.getEventType())));
        for (AuditLogEntity audit : audits) {
            for (String text : List.of(
                String.valueOf(audit.getActionSummary()),
                String.valueOf(audit.getBeforeStateJson()),
                String.valueOf(audit.getAfterStateJson())
            )) {
                assertFalse(text.contains(opAPass));
                assertFalse(text.contains(adminPass));
                assertFalse(text.contains(ephemeralJwtSecret));
                assertFalse(text.contains(opAJwt));
            }
        }
    }

    private String extractDataField(MvcResult result, String field) throws Exception {
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString());
        JsonNode node = root.path("data").path(field);
        assertFalse(node.isMissingNode(), "Expected data." + field + " in response");
        return node.asString();
    }

    private InstrumentEntity ensureInstrument(String symbol, String assetName) {
        return instrumentRepository.findBySymbol(symbol).orElseGet(() -> {
            InstrumentEntity entity = new InstrumentEntity();
            entity.setExternalUuid(UuidV7Generator.generate());
            entity.setSymbol(symbol);
            entity.setAssetName(assetName);
            entity.setAssetClass(AssetClass.CRYPTO);
            entity.setIsSupported(Boolean.TRUE);
            return instrumentRepository.saveAndFlush(entity);
        });
    }

    private ExchangeEntity ensureExchange(String code, String displayName) {
        return exchangeRepository.findByExchangeCode(code).orElseGet(() -> {
            ExchangeEntity entity = new ExchangeEntity();
            entity.setExternalUuid(UuidV7Generator.generate());
            entity.setExchangeCode(code);
            entity.setDisplayName(displayName);
            entity.setRestBaseUrl("https://api.india.delta.exchange");
            entity.setWsBaseUrl("wss://socket.india.delta.exchange");
            entity.setIsActive(Boolean.FALSE);
            return exchangeRepository.saveAndFlush(entity);
        });
    }

    private ExchangeAccountEntity ensureExchangeAccount(UserEntity owner, ExchangeEntity exchange, String label) {
        ExchangeAccountEntity entity = new ExchangeAccountEntity();
        entity.setExternalUuid(UuidV7Generator.generate());
        entity.setUser(owner);
        entity.setExchange(exchange);
        entity.setAccountLabel(label);
        entity.setEnvironmentMode(EnvironmentMode.SANDBOX);
        entity.setConnectionStatus(ExchangeConnectionStatus.DISCONNECTED);
        entity.setLiveTradingEnabled(Boolean.FALSE);
        entity.setWithdrawalsDisabledVerified(Boolean.TRUE);
        return exchangeAccountRepository.saveAndFlush(entity);
    }

    private UserEntity createVerifiedUserWithRole(
        String username,
        String email,
        String rawPassword,
        String roleCode
    ) {
        UserEntity user = new UserEntity();
        user.setExternalUuid(UuidV7Generator.generate());
        user.setUsername(username);
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(rawPassword));
        user.setDisplayName(username);
        user.setAccountStatus(AccountStatus.ACTIVE);
        user.setFailedLoginAttempts(0);
        user = userRepository.saveAndFlush(user);

        RoleEntity role = roleRepository.findByRoleCode(roleCode).orElseThrow();
        UserRoleEntity grant = new UserRoleEntity();
        grant.setId(new UserRoleId(user.getId(), role.getId()));
        grant.setUser(user);
        grant.setRole(role);
        grant.setGrantedAtUtc(Instant.now());
        userRoleRepository.saveAndFlush(grant);
        return user;
    }

    private String loginJwt(String username, String password) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"identifier":"%s","password":"%s"}
                    """.formatted(username, password)))
            .andExpect(status().isOk())
            .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString())
            .path("data").path("accessToken").asString();
    }

    private static String runtimeUrl() {
        return "jdbc:mysql://127.0.0.1:" + ephemeralPort + "/" + DISPOSABLE_DB
            + "?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC&connectionTimeZone=UTC&characterEncoding=UTF-8";
    }

    private static void waitUntilReadyAndProvisionAccounts(int port, Path logFile) throws Exception {
        String adminUrl = "jdbc:mysql://127.0.0.1:" + port + "/?useSSL=false&allowPublicKeyRetrieval=true";
        long deadline = System.currentTimeMillis() + 30_000L;
        Exception lastError = null;
        while (System.currentTimeMillis() < deadline) {
            if (mysqldProcess != null && !mysqldProcess.isAlive()) {
                throw new IllegalStateException("Disposable mysqld exited prematurely: " + readLogTail(logFile));
            }
            try (
                Connection conn = DriverManager.getConnection(adminUrl, "root", "");
                Statement stmt = conn.createStatement()
            ) {
                stmt.execute("CREATE DATABASE IF NOT EXISTS " + DISPOSABLE_DB + " CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci");
                stmt.execute("CREATE USER 'algoforge_migrator'@'127.0.0.1' IDENTIFIED BY '" + disposableMigratorPassword + "'");
                stmt.execute(
                    "GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, DROP, REFERENCES, INDEX, ALTER, "
                        + "CREATE VIEW, SHOW VIEW, TRIGGER ON " + DISPOSABLE_DB + ".* TO 'algoforge_migrator'@'127.0.0.1'"
                );
                stmt.execute("CREATE USER 'algoforge_app'@'127.0.0.1' IDENTIFIED BY '" + disposableRuntimePassword + "'");
                stmt.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON " + DISPOSABLE_DB + ".* TO 'algoforge_app'@'127.0.0.1'");
                stmt.execute("FLUSH PRIVILEGES");
                return;
            } catch (Exception ex) {
                lastError = ex;
                sleepMillis(150);
            }
        }
        throw new IllegalStateException("Disposable MySQL failed to start: " + readLogTail(logFile), lastError);
    }

    private static String generateEphemeralSecret(int byteLength) {
        byte[] buf = new byte[byteLength];
        new SecureRandom().nextBytes(buf);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(buf);
    }

    private static Path resolveMysqldExecutable() {
        List<Path> candidates = new ArrayList<>();
        String mysqlHome = System.getenv("MYSQL_HOME");
        if (mysqlHome != null && !mysqlHome.isBlank()) {
            candidates.add(Path.of(mysqlHome, "bin", "mysqld.exe"));
        }
        candidates.add(Path.of("C:\\Program Files\\MySQL\\MySQL Server 8.0\\bin\\mysqld.exe"));
        for (Path candidate : candidates) {
            if (Files.isExecutable(candidate)) {
                return candidate;
            }
        }
        throw new IllegalStateException("Unable to locate mysqld.exe for disposable MySQL 8 instance");
    }

    private static int allocateEphemeralPort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            socket.setReuseAddress(true);
            return socket.getLocalPort();
        }
    }

    private static void cleanupDisposableMySql() {
        Process proc = mysqldProcess;
        if (proc != null && proc.isAlive()) {
            try (
                Connection conn = DriverManager.getConnection(
                    "jdbc:mysql://127.0.0.1:" + ephemeralPort + "/?useSSL=false&allowPublicKeyRetrieval=true",
                    "root",
                    ""
                );
                Statement stmt = conn.createStatement()
            ) {
                stmt.execute("SHUTDOWN");
            } catch (Exception ignored) {
                // Fall back to process termination
            }
            try {
                if (!proc.waitFor(10, TimeUnit.SECONDS)) {
                    proc.destroy();
                    if (!proc.waitFor(5, TimeUnit.SECONDS)) {
                        proc.destroyForcibly();
                        proc.waitFor(5, TimeUnit.SECONDS);
                    }
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                proc.destroyForcibly();
            }
        }
        Path root = tempRoot;
        if (root != null && Files.exists(root)) {
            for (int attempt = 0; attempt < 5; attempt++) {
                try (Stream<Path> walk = Files.walk(root)) {
                    walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                        try {
                            Files.deleteIfExists(path);
                        } catch (IOException ignored) {
                            // Retry next attempt
                        }
                    });
                } catch (IOException ignored) {
                    // Retry next attempt
                }
                if (!Files.exists(root)) {
                    break;
                }
                sleepMillis(150);
            }
        }
    }

    private static String readLogTail(Path logFile) {
        try {
            if (!Files.exists(logFile)) {
                return "<no log file>";
            }
            String content = Files.readString(logFile);
            int max = 2000;
            return content.length() <= max ? content : content.substring(content.length() - max);
        } catch (IOException e) {
            return "<unreadable log: " + e.getMessage() + ">";
        }
    }

    private static void sleepMillis(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted during portfolio integration test", e);
        }
    }
}
