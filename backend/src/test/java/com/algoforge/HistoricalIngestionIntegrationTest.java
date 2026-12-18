package com.algoforge;

import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.config.MarketDataProperties;
import com.algoforge.entity.ExchangeEntity;
import com.algoforge.entity.HistoricalCandleEntity;
import com.algoforge.entity.HistoricalDataJobEntity;
import com.algoforge.entity.InstrumentEntity;
import com.algoforge.entity.MarketDataGapEntity;
import com.algoforge.entity.RoleEntity;
import com.algoforge.entity.SystemEventEntity;
import com.algoforge.entity.UserEntity;
import com.algoforge.entity.UserRoleEntity;
import com.algoforge.entity.UserRoleId;
import com.algoforge.enums.AccountStatus;
import com.algoforge.enums.DataQualityStatus;
import com.algoforge.enums.HistoricalDataJobStatus;
import com.algoforge.enums.MarketDataGapStatus;
import com.algoforge.enums.StrategyTimeframe;
import com.algoforge.repository.ExchangeRepository;
import com.algoforge.repository.HistoricalCandleRepository;
import com.algoforge.repository.HistoricalDataJobRepository;
import com.algoforge.repository.InstrumentRepository;
import com.algoforge.repository.MarketDataGapRepository;
import com.algoforge.repository.MarketDataSourceRepository;
import com.algoforge.repository.RoleRepository;
import com.algoforge.repository.SystemEventRepository;
import com.algoforge.repository.UserRepository;
import com.algoforge.repository.UserRoleRepository;
import com.algoforge.service.identity.RbacConstants;
import com.algoforge.service.marketdata.MarketDataInstrumentCatalog;
import com.algoforge.service.marketdata.delta.DeltaIndiaApiDtos.DeltaCandleBar;
import com.algoforge.service.marketdata.delta.DeltaIndiaApiDtos.DeltaCandleBatchResult;
import com.algoforge.service.marketdata.historical.HistoricalDataIngestionJobService;
import com.algoforge.service.marketdata.historical.HistoricalGapTrackingService;
import jakarta.servlet.Filter;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.core.env.Environment;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestClient;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Full Spring Boot + disposable MySQL 8.0.46 verification of Phase 16.4.3.4:
 * - Flyway V14 -> V15 migration safety & V1-V14 checksum preservation
 * - V15 schema integrity & zero FLOAT/DOUBLE columns
 * - Fail-closed disabled defaults & RBAC authorization
 * - Multi-window (>4,000 candle) pagination, idempotency, conflicting candle protection
 * - Checkpoint rollback atomicity, HTTP 429 rate-limit / partial failure gap persistence
 * - Missing-interval gap detection, overlap merging, cross-scope repair rejection & gap resolution
 */
@SpringBootTest(
    classes = {AlgoForgeApplication.class, HistoricalIngestionIntegrationTest.MockDeltaTransportConfig.class},
    webEnvironment = SpringBootTest.WebEnvironment.MOCK
)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class HistoricalIngestionIntegrationTest {

    private static final String DISPOSABLE_DB = "algoforge_disposable_hist";
    private static final String DISPOSABLE_INC_DB = "algoforge_disposable_hist_inc";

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
    @Autowired private Environment environment;
    @Autowired private MarketDataProperties marketDataProperties;
    @Autowired private TestDeltaTransport testDeltaTransport;

    @Autowired private UserRepository userRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private UserRoleRepository userRoleRepository;
    @Autowired private ExchangeRepository exchangeRepository;
    @Autowired private InstrumentRepository instrumentRepository;
    @Autowired private HistoricalDataJobRepository jobRepository;
    @Autowired private HistoricalCandleRepository candleRepository;
    @Autowired private MarketDataGapRepository gapRepository;
    @Autowired private MarketDataSourceRepository marketDataSourceRepository;
    @Autowired private SystemEventRepository systemEventRepository;
    @Autowired private HistoricalDataIngestionJobService ingestionJobService;
    @Autowired private HistoricalGapTrackingService gapTrackingService;
    @Autowired private PlatformTransactionManager transactionManager;

    private MockMvc mockMvc;
    private String viewerJwt;
    private String traderJwt;

    record TestDeltaTransport(RestClient restClient, MockRestServiceServer server) {
    }

    @TestConfiguration
    static class MockDeltaTransportConfig {

        @Bean
        TestDeltaTransport testDeltaTransport() {
            RestClient.Builder builder = RestClient.builder();
            MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
            return new TestDeltaTransport(builder.build(), server);
        }

        @Bean
        @Primary
        @Qualifier("deltaIndiaPublicRestClient")
        RestClient testDeltaIndiaRestClient(TestDeltaTransport transport) {
            return transport.restClient();
        }
    }

    @BeforeAll
    static void startDisposableMySql() throws Exception {
        previousDefaultTimeZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));

        disposableRuntimePassword = generateEphemeralSecret(24);
        disposableMigratorPassword = generateEphemeralSecret(24);
        ephemeralJwtSecret = generateEphemeralSecret(48);

        tempRoot = Files.createTempDirectory("algoforge-mysql-hist-");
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

        Runtime.getRuntime().addShutdownHook(new Thread(HistoricalIngestionIntegrationTest::cleanupDisposableMySql));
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
        String runtimeUrl = jdbcUrl(DISPOSABLE_DB);
        registry.add("spring.datasource.url", () -> runtimeUrl);
        registry.add("spring.datasource.username", () -> "algoforge_app");
        registry.add("spring.datasource.password", () -> disposableRuntimePassword);
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> "10");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
        registry.add("spring.flyway.enabled", () -> "true");
        registry.add("spring.flyway.url", () -> runtimeUrl);
        registry.add("spring.flyway.user", () -> "algoforge_migrator");
        registry.add("spring.flyway.password", () -> disposableMigratorPassword);
        registry.add("spring.flyway.schemas", () -> DISPOSABLE_DB);
        registry.add("spring.flyway.clean-disabled", () -> "true");
        registry.add("algoforge.security.bcrypt-strength", () -> "10");
        registry.add("algoforge.security.jwt.signing-secret", () -> ephemeralJwtSecret);
        registry.add("algoforge.security.jwt.access-token-ttl-seconds", () -> "300");
        registry.add("algoforge.exchange.delta-india.enabled", () -> "false");
        registry.add("algoforge.market-data.delta-india.enabled", () -> "false");
        registry.add("algoforge.market-data.delta-india.ws-enabled", () -> "false");
        registry.add("algoforge.market-data.delta-india.min-request-interval-ms", () -> "0");
        registry.add("algoforge.market-data.delta-india.initial-backoff", () -> "0ms");
        registry.add("algoforge.market-data.delta-india.historical-rate-limit-backoff", () -> "1ms");
    }

    @BeforeEach
    void setupEach() throws Exception {
        this.mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
            .addFilters(springSecurityFilterChain)
            .build();
        this.testDeltaTransport.server().reset();
        this.marketDataProperties.getDeltaIndia().setEnabled(false);
        this.marketDataProperties.getDeltaIndia().setHistoricalBatchSize(2000);
        this.marketDataProperties.getDeltaIndia().setHistoricalMaxJobRetries(1);

        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            gapRepository.deleteAll();
            candleRepository.deleteAll();
            jobRepository.deleteAll();
        });

        this.viewerJwt = ensureUserAndLogin("hist_viewer_u1", RbacConstants.ROLE_VIEWER);
        this.traderJwt = ensureUserAndLogin("hist_operator_u1", RbacConstants.ROLE_OPERATOR);
    }

    @Test
    void shouldValidateIncrementalV14ToV15MigrationChecksumsAndSchemaIntegrity() throws Exception {
        assertEquals("false", environment.getProperty("algoforge.exchange.delta-india.enabled"));
        assertFalse(marketDataProperties.getDeltaIndia().isEnabled());

        try (
            Connection conn = DriverManager.getConnection(jdbcUrl(DISPOSABLE_DB), "algoforge_migrator", disposableMigratorPassword);
            PreparedStatement ps = conn.prepareStatement("""
                SELECT COLUMN_NAME, DATA_TYPE
                  FROM INFORMATION_SCHEMA.COLUMNS
                 WHERE TABLE_SCHEMA = ?
                   AND TABLE_NAME IN ('historical_data_jobs', 'market_data_gaps', 'historical_candles')
                   AND DATA_TYPE IN ('float', 'double')
                """)
        ) {
            ps.setString(1, DISPOSABLE_DB);
            try (ResultSet rs = ps.executeQuery()) {
                assertFalse(rs.next(), "V15 historical tables must never use FLOAT or DOUBLE");
            }
        }

        String incUrl = jdbcUrl(DISPOSABLE_INC_DB);
        Flyway toV14 = Flyway.configure()
            .dataSource(incUrl, "algoforge_migrator", disposableMigratorPassword)
            .locations("classpath:db/migration")
            .schemas(DISPOSABLE_INC_DB)
            .target("14")
            .load();
        assertEquals(14, toV14.migrate().migrationsExecuted);
        Map<String, Integer> v14Checksums = readChecksums(incUrl);
        assertEquals(14, v14Checksums.size());

        Flyway toV15 = Flyway.configure()
            .dataSource(incUrl, "algoforge_migrator", disposableMigratorPassword)
            .locations("classpath:db/migration")
            .schemas(DISPOSABLE_INC_DB)
            .target("15")
            .load();
        assertEquals(1, toV15.migrate().migrationsExecuted);
        Map<String, Integer> v15Checksums = readChecksums(incUrl);
        assertEquals(15, v15Checksums.size());
        for (Map.Entry<String, Integer> entry : v14Checksums.entrySet()) {
            assertEquals(entry.getValue(), v15Checksums.get(entry.getKey()), "Checksum drifted for V" + entry.getKey());
        }
    }

    @Test
    void shouldEnforceRbacValidateUnsupportedInputsAndBlockOverlappingJobs() throws Exception {
        String createBtcBody = """
            {
              "symbol": "BTC",
              "timeframe": "1h",
              "rangeStartUtc": "2026-01-01T00:00:00Z",
              "rangeEndUtc": "2026-01-01T06:00:00Z",
              "autoExecute": false
            }
            """;

        // Unauthenticated blocked
        mockMvc.perform(post("/api/v1/market-data/historical/jobs")
                .contentType(MediaType.APPLICATION_JSON)
                .content(createBtcBody))
            .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/v1/market-data/historical/candles")
                .param("symbol", "BTC")
                .param("timeframe", "1h"))
            .andExpect(status().isUnauthorized());

        // VIEWER lacks MARKET_DATA_MANAGE on POST, but can read GET endpoints
        mockMvc.perform(post("/api/v1/market-data/historical/jobs")
                .header("Authorization", "Bearer " + viewerJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(createBtcBody))
            .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/market-data/historical/jobs")
                .header("Authorization", "Bearer " + viewerJwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true));

        // Unsupported instrument rejected
        mockMvc.perform(post("/api/v1/market-data/historical/jobs")
                .header("Authorization", "Bearer " + traderJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "symbol": "DOGE",
                      "timeframe": "1h",
                      "rangeStartUtc": "2026-01-01T00:00:00Z",
                      "rangeEndUtc": "2026-01-01T06:00:00Z"
                    }
                    """))
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.code").value("UNSUPPORTED_INSTRUMENT"));

        // Create job safely while market-data engine disabled -> 201 QUEUED
        MvcResult createdRes = mockMvc.perform(post("/api/v1/market-data/historical/jobs")
                .header("Authorization", "Bearer " + traderJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(createBtcBody))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.jobStatus").value("QUEUED"))
            .andExpect(jsonPath("$.data.symbol").value("BTC"))
            .andReturn();
        String jobUuid = objectMapper.readTree(createdRes.getResponse().getContentAsString())
            .path("data").path("jobUuid").asString();

        // Execute while engine disabled fails closed cleanly with 503 MARKET_DATA_DISABLED
        mockMvc.perform(post("/api/v1/market-data/historical/jobs/{jobUuid}/execute", jobUuid)
                .header("Authorization", "Bearer " + traderJwt))
            .andExpect(status().isServiceUnavailable())
            .andExpect(jsonPath("$.code").value("MARKET_DATA_DISABLED"));

        // Overlapping active/pending job on same (BTC, 1h) range -> 409 HISTORICAL_JOB_OVERLAP
        mockMvc.perform(post("/api/v1/market-data/historical/jobs")
                .header("Authorization", "Bearer " + traderJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "symbol": "BTC",
                      "timeframe": "1h",
                      "rangeStartUtc": "2026-01-01T03:00:00Z",
                      "rangeEndUtc": "2026-01-01T09:00:00Z"
                    }
                    """))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("HISTORICAL_JOB_OVERLAP"));

        // Different timeframe or non-overlapping range succeeds
        mockMvc.perform(post("/api/v1/market-data/historical/jobs")
                .header("Authorization", "Bearer " + traderJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "symbol": "BTC",
                      "timeframe": "4h",
                      "rangeStartUtc": "2026-01-01T00:00:00Z",
                      "rangeEndUtc": "2026-01-01T08:00:00Z"
                    }
                    """))
            .andExpect(status().isCreated());
    }

    @Test
    void shouldPaginateOverFourThousandCandlesIdempotentlyProtectVerifiedCandlesAndReportCoverage() throws Exception {
        marketDataProperties.getDeltaIndia().setEnabled(true);
        marketDataProperties.getDeltaIndia().setHistoricalBatchSize(2000);

        Instant start = Instant.parse("2026-02-01T00:00:00Z");
        Instant mid1 = start.plusSeconds(2000 * 60L);
        Instant mid2 = mid1.plusSeconds(2000 * 60L);
        Instant end = mid2.plusSeconds(500 * 60L); // 4,500 closed 1m bars -> 3 batches (2000 + 2000 + 500)

        expectCandleBatchRequest("BTCUSD", "1m", start, mid1, buildCandlePayload(start, 60L, 2000, true, null));
        expectCandleBatchRequest("BTCUSD", "1m", mid1, mid2, buildCandlePayload(mid1, 60L, 2000, true, null));
        expectCandleBatchRequest("BTCUSD", "1m", mid2, end, buildCandlePayload(mid2, 60L, 500, false, null));

        MvcResult runRes = mockMvc.perform(post("/api/v1/market-data/historical/jobs")
                .header("Authorization", "Bearer " + traderJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "symbol": "BTC",
                      "timeframe": "1m",
                      "rangeStartUtc": "%s",
                      "rangeEndUtc": "%s",
                      "autoExecute": true
                    }
                    """.formatted(start, end)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.jobStatus").value("COMPLETED"))
            .andExpect(jsonPath("$.data.candlesFetched").value(4500))
            .andExpect(jsonPath("$.data.candlesInserted").value(4500))
            .andExpect(jsonPath("$.data.duplicateCandlesSkipped").value(0))
            .andReturn();
        testDeltaTransport.server().verify();

        String firstJobUuid = objectMapper.readTree(runRes.getResponse().getContentAsString())
            .path("data").path("jobUuid").asString();
        assertEquals(end, jobRepository.findByExternalUuid(UUID.fromString(firstJobUuid)).orElseThrow().getLastCheckpointUtc());

        // Verify persisted MySQL candles via GET /candles + pagination
        mockMvc.perform(get("/api/v1/market-data/historical/candles")
                .header("Authorization", "Bearer " + viewerJwt)
                .param("symbol", "BTC")
                .param("timeframe", "1m")
                .param("fromUtc", start.toString())
                .param("toUtc", end.toString())
                .param("page", "0")
                .param("size", "1000"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.totalElements").value(4500))
            .andExpect(jsonPath("$.data.items", hasSize(1000)))
            .andExpect(jsonPath("$.data.items[0].source").value("DELTA_INDIA_REST"));

        // Verify exact 100.00% coverage summary
        mockMvc.perform(get("/api/v1/market-data/historical/coverage")
                .header("Authorization", "Bearer " + viewerJwt)
                .param("symbol", "BTC")
                .param("timeframe", "1m")
                .param("fromUtc", start.toString())
                .param("toUtc", end.toString()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.expectedClosedCandles").value(4500))
            .andExpect(jsonPath("$.data.totalStoredCandles").value(4500))
            .andExpect(jsonPath("$.data.cleanCandles").value(4500))
            .andExpect(jsonPath("$.data.openGapCount").value(0))
            .andExpect(jsonPath("$.data.completenessPct").value(100.0))
            .andExpect(jsonPath("$.data.completeForRequestedRange").value(true));

        // Second overlapping backfill of first 2 bars: bar[0] identical, bar[1] CONFLICTING close price!
        testDeltaTransport.server().reset();
        Instant reWindowEnd = start.plusSeconds(120L);
        String originalCloseBar1 = candleRepository.findStoredCandlesInRange(
            exchangeRepository.findByExchangeCode("DELTA_INDIA").orElseThrow().getId(),
            instrumentRepository.findBySymbol("BTC").orElseThrow().getId(),
            StrategyTimeframe.M1,
            start,
            reWindowEnd,
            true,
            PageRequest.of(0, 10)
        ).getContent().get(1).getClosePrice().toPlainString();

        String reIngestPayload = buildCandlePayload(start, 60L, 2, false, Map.of(1, "99999.99"));
        expectCandleBatchRequest("BTCUSD", "1m", start, reWindowEnd, reIngestPayload);

        mockMvc.perform(post("/api/v1/market-data/historical/jobs")
                .header("Authorization", "Bearer " + traderJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "symbol": "BTC",
                      "timeframe": "1m",
                      "rangeStartUtc": "%s",
                      "rangeEndUtc": "%s",
                      "autoExecute": true
                    }
                    """.formatted(start, reWindowEnd)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.jobStatus").value("COMPLETED"))
            .andExpect(jsonPath("$.data.candlesInserted").value(0))
            .andExpect(jsonPath("$.data.duplicateCandlesSkipped").value(1))
            .andExpect(jsonPath("$.data.invalidCandlesRejected").value(1));

        // Verified DB candle MUST NOT be silently overwritten
        HistoricalCandleEntity protectedCandle = candleRepository.findStoredCandlesInRange(
            exchangeRepository.findByExchangeCode("DELTA_INDIA").orElseThrow().getId(),
            instrumentRepository.findBySymbol("BTC").orElseThrow().getId(),
            StrategyTimeframe.M1,
            start,
            reWindowEnd,
            true,
            PageRequest.of(0, 10)
        ).getContent().get(1);
        assertEquals(new BigDecimal(originalCloseBar1).stripTrailingZeros(),
            protectedCandle.getClosePrice().stripTrailingZeros());

        List<SystemEventEntity> events = systemEventRepository.findAll();
        assertTrue(events.stream().anyMatch(e -> "CONFLICTING_CANDLE_DETECTED".equals(e.getEventCode())));
    }

    @Test
    void shouldSupportPauseResumeCancelPartialFailureAndCheckpointRollbackAtomicity() throws Exception {
        // 1. State machine: QUEUED -> PAUSED -> QUEUED -> CANCELLED -> immutable terminal
        Instant t0 = Instant.parse("2026-02-10T00:00:00Z");
        Instant t4 = t0.plusSeconds(4 * 3600L);
        MvcResult createdRes = mockMvc.perform(post("/api/v1/market-data/historical/jobs")
                .header("Authorization", "Bearer " + traderJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"symbol":"ETH","timeframe":"1h","rangeStartUtc":"%s","rangeEndUtc":"%s","autoExecute":false}
                    """.formatted(t0, t4)))
            .andExpect(status().isCreated())
            .andReturn();
        String lifecycleUuid = objectMapper.readTree(createdRes.getResponse().getContentAsString())
            .path("data").path("jobUuid").asString();

        mockMvc.perform(post("/api/v1/market-data/historical/jobs/{id}/pause", lifecycleUuid)
                .header("Authorization", "Bearer " + traderJwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.jobStatus").value("PAUSED"));

        mockMvc.perform(post("/api/v1/market-data/historical/jobs/{id}/resume", lifecycleUuid)
                .header("Authorization", "Bearer " + traderJwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.jobStatus").value("QUEUED"));

        mockMvc.perform(post("/api/v1/market-data/historical/jobs/{id}/cancel", lifecycleUuid)
                .header("Authorization", "Bearer " + traderJwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.jobStatus").value("CANCELLED"));

        mockMvc.perform(post("/api/v1/market-data/historical/jobs/{id}/resume", lifecycleUuid)
                .header("Authorization", "Bearer " + traderJwt))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("INVALID_JOB_STATE_TRANSITION"));

        // 2. Partial failure (batch 1 succeeds -> checkpoint committed; batch 2 hits 429 exhausting retries -> FAILED + RATE_LIMITED gap)
        marketDataProperties.getDeltaIndia().setEnabled(true);
        marketDataProperties.getDeltaIndia().setHistoricalBatchSize(2);
        marketDataProperties.getDeltaIndia().setHistoricalMaxJobRetries(1);

        Instant p0 = Instant.parse("2026-02-11T00:00:00Z");
        Instant p2 = p0.plusSeconds(2 * 3600L);
        Instant p4 = p0.plusSeconds(4 * 3600L);

        expectCandleBatchRequest("ETHUSD", "1h", p0, p2, buildCandlePayload(p0, 3600L, 2, false, null));
        testDeltaTransport.server().expect(method(HttpMethod.GET))
            .andExpect(requestTo("https://api.india.delta.exchange/v2/history/candles?symbol=ETHUSD&resolution=1h&start="
                + p2.getEpochSecond() + "&end=" + p4.getEpochSecond()))
            .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));
        testDeltaTransport.server().expect(method(HttpMethod.GET))
            .andExpect(requestTo("https://api.india.delta.exchange/v2/history/candles?symbol=ETHUSD&resolution=1h&start="
                + p2.getEpochSecond() + "&end=" + p4.getEpochSecond()))
            .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));

        MvcResult failedRun = mockMvc.perform(post("/api/v1/market-data/historical/jobs")
                .header("Authorization", "Bearer " + traderJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"symbol":"ETH","timeframe":"1h","rangeStartUtc":"%s","rangeEndUtc":"%s","autoExecute":true}
                    """.formatted(p0, p4)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.jobStatus").value("FAILED"))
            .andExpect(jsonPath("$.data.candlesInserted").value(2))
            .andExpect(jsonPath("$.data.lastCheckpointUtc").value(p2.toString()))
            .andReturn();
        testDeltaTransport.server().verify();

        String failedJobUuid = objectMapper.readTree(failedRun.getResponse().getContentAsString())
            .path("data").path("jobUuid").asString();
        assertNotNull(jobRepository.findByExternalUuid(UUID.fromString(failedJobUuid)).orElseThrow().getFailureReason());

        mockMvc.perform(get("/api/v1/market-data/historical/gaps")
                .header("Authorization", "Bearer " + viewerJwt)
                .param("symbol", "ETH")
                .param("timeframe", "1h"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.items", hasSize(1)))
            .andExpect(jsonPath("$.data.items[0].gapStatus").value("OPEN"))
            .andExpect(jsonPath("$.data.items[0].gapCause").value("RATE_LIMITED"))
            .andExpect(jsonPath("$.data.items[0].gapStartUtc").value(p2.toString()))
            .andExpect(jsonPath("$.data.items[0].gapEndUtc").value(p4.toString()));

        List<SystemEventEntity> events = systemEventRepository.findAll();
        assertTrue(events.stream().anyMatch(e -> "HISTORICAL_RATE_LIMITED".equals(e.getEventCode())));
        assertTrue(events.stream().anyMatch(e -> "HISTORICAL_JOB_FAILED".equals(e.getEventCode())));

        // 3. Atomic checkpoint rollback invariant: force RuntimeException after persist -> checkpoint must NOT advance
        ExchangeEntity exch = exchangeRepository.findByExchangeCode(MarketDataInstrumentCatalog.EXCHANGE_CODE_DELTA_INDIA).orElseThrow();
        InstrumentEntity paxg = instrumentRepository.findBySymbol("PAXG").orElseThrow();
        HistoricalDataJobEntity rollbackJob = new HistoricalDataJobEntity();
        rollbackJob.setExternalUuid(UUID.randomUUID());
        rollbackJob.setExchange(exch);
        rollbackJob.setInstrument(paxg);
        rollbackJob.setMarketDataSource(
            marketDataSourceRepository.findBySourceCode(MarketDataInstrumentCatalog.DATA_SOURCE_DELTA_INDIA_REST).orElseThrow()
        );
        rollbackJob.setTimeframe(StrategyTimeframe.H1);
        rollbackJob.setRangeStartUtc(p0);
        rollbackJob.setRangeEndUtc(p2);
        rollbackJob.setDataQualityStatus(DataQualityStatus.STALE);
        rollbackJob.setJobStatus(HistoricalDataJobStatus.RUNNING);
        rollbackJob = jobRepository.saveAndFlush(rollbackJob);
        UUID rbUuid = rollbackJob.getExternalUuid();

        DeltaCandleBatchResult syntheticBatch = new DeltaCandleBatchResult(
            List.of(new DeltaCandleBar(
                "PAXG", "PAXGUSD", StrategyTimeframe.H1,
                p0, p0.plusSeconds(3600L),
                new BigDecimal("2900"), new BigDecimal("2910"),
                new BigDecimal("2895"), new BigDecimal("2905"),
                new BigDecimal("50")
            )),
            1, 0, false, List.of()
        );

        assertThrows(IllegalStateException.class, () ->
            new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                ingestionJobService.persistBatchInternal(
                    rbUuid, "PAXG", StrategyTimeframe.H1, p0, p2, syntheticBatch, 0, Instant.now()
                );
                throw new IllegalStateException("Simulated crash before commit");
            })
        );

        HistoricalDataJobEntity afterRollback = jobRepository.findByExternalUuid(rbUuid).orElseThrow();
        assertNull(afterRollback.getLastCheckpointUtc(), "Checkpoint must roll back atomically with candle batch");
        assertEquals(0, afterRollback.getCandlesInserted());
        assertEquals(0L, candleRepository.findStoredCandlesInRange(
            exch.getId(), paxg.getId(), StrategyTimeframe.H1, p0, p2, false, PageRequest.of(0, 10)
        ).getTotalElements());
    }

    @Test
    void shouldDetectMergeGapsRejectCrossScopeRepairAndResolveTargetGap() throws Exception {
        marketDataProperties.getDeltaIndia().setEnabled(true);
        marketDataProperties.getDeltaIndia().setHistoricalBatchSize(2);

        Instant h0 = Instant.parse("2026-02-15T00:00:00Z");
        Instant h1 = h0.plusSeconds(3600L);
        Instant h2 = h0.plusSeconds(2 * 3600L);
        Instant h3 = h0.plusSeconds(3 * 3600L);
        Instant h4 = h0.plusSeconds(4 * 3600L);

        // Window 1 [h0, h2): only bar h0 returned -> missing [h1, h2)
        expectCandleBatchRequest("PAXGUSD", "1h", h0, h2, buildCandlePayload(h0, 3600L, 1, false, null));
        // Window 2 [h2, h4): empty [] returned -> missing [h2, h4), merges cleanly with [h1, h2) into [h1, h4)!
        expectCandleBatchRequest("PAXGUSD", "1h", h2, h4, "{\"success\":true,\"result\":[]}");

        mockMvc.perform(post("/api/v1/market-data/historical/jobs")
                .header("Authorization", "Bearer " + traderJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"symbol":"PAXG","timeframe":"1h","rangeStartUtc":"%s","rangeEndUtc":"%s","autoExecute":true}
                    """.formatted(h0, h4)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.jobStatus").value("COMPLETED_WITH_GAPS"))
            .andExpect(jsonPath("$.data.candlesInserted").value(1));
        testDeltaTransport.server().verify();

        // Check merged gap [h1, h4) = 3 missing candles
        MvcResult gapsRes = mockMvc.perform(get("/api/v1/market-data/historical/gaps")
                .header("Authorization", "Bearer " + viewerJwt)
                .param("symbol", "PAXG")
                .param("timeframe", "1h"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.items", hasSize(1)))
            .andExpect(jsonPath("$.data.items[0].gapStartUtc").value(h1.toString()))
            .andExpect(jsonPath("$.data.items[0].gapEndUtc").value(h4.toString()))
            .andExpect(jsonPath("$.data.items[0].expectedMissingCandles").value(3))
            .andExpect(jsonPath("$.data.items[0].gapStatus").value("OPEN"))
            .andExpect(jsonPath("$.data.items[0].gapCause").value("UPSTREAM_EMPTY"))
            .andReturn();
        String gapUuidStr = objectMapper.readTree(gapsRes.getResponse().getContentAsString())
            .path("data").path("items").get(0).path("gapUuid").asString();
        UUID gapUuid = UUID.fromString(gapUuidStr);

        // Cross-instrument / cross-timeframe repair assignment rejected with 422
        MvcResult btcJobRes = mockMvc.perform(post("/api/v1/market-data/historical/jobs")
                .header("Authorization", "Bearer " + traderJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"symbol":"BTC","timeframe":"1h","rangeStartUtc":"%s","rangeEndUtc":"%s","autoExecute":false}
                    """.formatted(h1, h4)))
            .andExpect(status().isCreated())
            .andReturn();
        UUID wrongScopeJobUuid = UUID.fromString(objectMapper.readTree(btcJobRes.getResponse().getContentAsString())
            .path("data").path("jobUuid").asString());

        BusinessRuleViolationException mismatchEx = assertThrows(
            BusinessRuleViolationException.class,
            () -> gapTrackingService.bindRepairJobToGap(gapUuid, wrongScopeJobUuid, Instant.now())
        );
        assertEquals("GAP_REPAIR_SCOPE_MISMATCH", mismatchEx.getErrorCode());

        // Targeted repair execution [h1, h4) -> 2 + 1 bars resolve the gap cleanly!
        testDeltaTransport.server().reset();
        expectCandleBatchRequest("PAXGUSD", "1h", h1, h3, buildCandlePayload(h1, 3600L, 2, false, null));
        expectCandleBatchRequest("PAXGUSD", "1h", h3, h4, buildCandlePayload(h3, 3600L, 1, false, null));

        mockMvc.perform(post("/api/v1/market-data/historical/gaps/{gapUuid}/repair", gapUuidStr)
                .header("Authorization", "Bearer " + traderJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"autoExecute\":true}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.jobStatus").value("COMPLETED"))
            .andExpect(jsonPath("$.data.candlesInserted").value(3));
        testDeltaTransport.server().verify();

        MarketDataGapEntity resolvedGap = gapRepository.findByExternalUuid(gapUuid).orElseThrow();
        assertEquals(MarketDataGapStatus.RESOLVED, resolvedGap.getGapStatus());
        assertNotNull(resolvedGap.getResolvedAtUtc());
        assertNotNull(resolvedGap.getRepairJob());

        // Coverage for [h0, h4) is now 100.00% complete
        mockMvc.perform(get("/api/v1/market-data/historical/coverage")
                .header("Authorization", "Bearer " + viewerJwt)
                .param("symbol", "PAXG")
                .param("timeframe", "1h")
                .param("fromUtc", h0.toString())
                .param("toUtc", h4.toString()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.expectedClosedCandles").value(4))
            .andExpect(jsonPath("$.data.totalStoredCandles").value(4))
            .andExpect(jsonPath("$.data.openGapCount").value(0))
            .andExpect(jsonPath("$.data.completenessPct").value(100.0))
            .andExpect(jsonPath("$.data.completeForRequestedRange").value(true));
    }

    private void expectCandleBatchRequest(
        String exchangeSymbol,
        String resolution,
        Instant from,
        Instant to,
        String jsonBody
    ) {
        String expectedUrl = "https://api.india.delta.exchange/v2/history/candles?symbol="
            + exchangeSymbol
            + "&resolution=" + resolution
            + "&start=" + from.getEpochSecond()
            + "&end=" + to.getEpochSecond();

        testDeltaTransport.server()
            .expect(method(HttpMethod.GET))
            .andExpect(requestTo(expectedUrl))
            .andExpect(headerDoesNotExist("Authorization"))
            .andExpect(headerDoesNotExist("api-key"))
            .andRespond(withSuccess(jsonBody, MediaType.APPLICATION_JSON));
    }

    private static String buildCandlePayload(
        Instant startUtc,
        long stepSeconds,
        int count,
        boolean reverseOrder,
        Map<Integer, String> closeOverrides
    ) {
        StringBuilder sb = new StringBuilder(count * 96);
        sb.append("{\"success\":true,\"result\":[");
        for (int i = 0; i < count; i++) {
            int idx = reverseOrder ? (count - 1 - i) : i;
            long ts = startUtc.getEpochSecond() + (idx * stepSeconds);
            BigDecimal base = new BigDecimal("50000.00").add(BigDecimal.valueOf(idx));
            String closeVal = (closeOverrides != null && closeOverrides.containsKey(idx))
                ? closeOverrides.get(idx)
                : base.add(new BigDecimal("1.50")).toPlainString();
            if (i > 0) {
                sb.append(',');
            }
            sb.append("{\"time\":").append(ts)
                .append(",\"open\":").append(base.toPlainString())
                .append(",\"high\":").append(new BigDecimal("100000.00").toPlainString())
                .append(",\"low\":").append(base.subtract(new BigDecimal("5.00")).toPlainString())
                .append(",\"close\":").append(closeVal)
                .append(",\"volume\":10.25}");
        }
        sb.append("]}");
        return sb.toString();
    }

    private String ensureUserAndLogin(String username, String roleCode) throws Exception {
        String rawPassword = "HistTest!Pass#2026";
        UserEntity existing = userRepository.findByUsername(username).orElse(null);
        if (existing == null) {
            UserEntity user = new UserEntity();
            user.setExternalUuid(UuidV7Generator.generate());
            user.setUsername(username);
            user.setEmail(username + "@algoforge.test");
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
        }

        MvcResult res = mockMvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"identifier\":\"%s\",\"password\":\"%s\"}".formatted(username, rawPassword)))
            .andExpect(status().isOk())
            .andReturn();
        JsonNode root = objectMapper.readTree(res.getResponse().getContentAsString());
        String jwt = root.path("data").path("accessToken").asString();
        assertNotNull(jwt);
        assertFalse(jwt.isBlank());
        return jwt;
    }

    private static Map<String, Integer> readChecksums(String jdbcUrl) throws Exception {
        Map<String, Integer> map = new HashMap<>();
        try (
            Connection conn = DriverManager.getConnection(jdbcUrl, "algoforge_migrator", disposableMigratorPassword);
            Statement stmt = conn.createStatement();
            ResultSet rs = stmt.executeQuery("SELECT version, checksum, success FROM flyway_schema_history ORDER BY installed_rank")
        ) {
            while (rs.next()) {
                assertEquals(1, rs.getInt("success"));
                map.put(rs.getString("version"), rs.getInt("checksum"));
            }
        }
        return map;
    }

    private static String jdbcUrl(String dbName) {
        return "jdbc:mysql://127.0.0.1:" + ephemeralPort + "/" + dbName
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
                stmt.execute("CREATE DATABASE IF NOT EXISTS " + DISPOSABLE_INC_DB + " CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci");
                stmt.execute("CREATE USER 'algoforge_migrator'@'127.0.0.1' IDENTIFIED BY '" + disposableMigratorPassword + "'");
                for (String db : List.of(DISPOSABLE_DB, DISPOSABLE_INC_DB)) {
                    stmt.execute(
                        "GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, DROP, REFERENCES, INDEX, ALTER, "
                            + "CREATE VIEW, SHOW VIEW, TRIGGER ON " + db + ".* TO 'algoforge_migrator'@'127.0.0.1'"
                    );
                }
                stmt.execute("CREATE USER 'algoforge_app'@'127.0.0.1' IDENTIFIED BY '" + disposableRuntimePassword + "'");
                stmt.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON " + DISPOSABLE_DB + ".* TO 'algoforge_app'@'127.0.0.1'");
                stmt.execute("FLUSH PRIVILEGES");
                return;
            } catch (Exception ex) {
                lastError = ex;
                Thread.sleep(250L);
            }
        }
        throw new IllegalStateException("Disposable MySQL failed to become ready: " + readLogTail(logFile), lastError);
    }

    private static String generateEphemeralSecret(int byteLen) {
        byte[] buf = new byte[byteLen];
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
        throw new IllegalStateException("Unable to locate mysqld.exe for disposable MySQL 8 validation");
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
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
                proc.destroyForcibly();
            }
        }
        if (tempRoot != null) {
            try (Stream<Path> walk = Files.walk(tempRoot)) {
                walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                    try {
                        Files.deleteIfExists(path);
                    } catch (IOException ignored) {
                        // Best-effort cleanup
                    }
                });
            } catch (IOException ignored) {
                // Best-effort cleanup
            }
        }
    }

    private static String readLogTail(Path logFile) {
        if (!Files.exists(logFile)) {
            return "<no log>";
        }
        try {
            List<String> lines = Files.readAllLines(logFile);
            int from = Math.max(0, lines.size() - 20);
            return String.join("\n", lines.subList(from, lines.size()));
        } catch (IOException ex) {
            return "<unreadable log: " + ex.getMessage() + ">";
        }
    }
}
