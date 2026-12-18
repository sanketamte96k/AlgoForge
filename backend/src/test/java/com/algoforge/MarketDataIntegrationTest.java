package com.algoforge;

import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.config.MarketDataProperties;
import com.algoforge.entity.ExchangeConnectionEventEntity;
import com.algoforge.entity.ExchangeContractSpecEntity;
import com.algoforge.entity.MarketDataStreamStateEntity;
import com.algoforge.entity.RoleEntity;
import com.algoforge.entity.UserEntity;
import com.algoforge.entity.UserRoleEntity;
import com.algoforge.entity.UserRoleId;
import com.algoforge.enums.AccountStatus;
import com.algoforge.enums.ExchangeChannelConnectionState;
import com.algoforge.enums.ExchangeChannelType;
import com.algoforge.enums.MarketDataChannelType;
import com.algoforge.enums.MarketDataStreamStatus;
import com.algoforge.repository.ExchangeConnectionEventRepository;
import com.algoforge.repository.ExchangeContractSpecRepository;
import com.algoforge.repository.ExchangeRepository;
import com.algoforge.repository.MarketDataStreamStateRepository;
import com.algoforge.repository.RolePermissionRepository;
import com.algoforge.repository.RoleRepository;
import com.algoforge.repository.UserRepository;
import com.algoforge.repository.UserRoleRepository;
import com.algoforge.service.identity.RbacConstants;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.metamodel.Attribute;
import jakarta.persistence.metamodel.EntityType;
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
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.client.RestClient;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Full Spring Boot + disposable MySQL 8.0.46 verification of Phase 16.4.3.2:
 * - Flyway V11 -> V12 -> V13 -> V14 migration safety and V1-V13 checksum preservation
 * - V14 schema constraints, zero FLOAT/DOUBLE types, verified Delta product IDs (27, 3136, 123006)
 * - Fail-closed disabled defaults and live-execution boundary preservation
 * - Route & method-level RBAC enforcement (MARKET_DATA_READ / MARKET_DATA_MANAGE)
 * - End-to-end mocked Delta public REST sync, ticker & candle normalization
 */
@SpringBootTest(
    classes = {AlgoForgeApplication.class, MarketDataIntegrationTest.MockDeltaTransportConfig.class},
    webEnvironment = SpringBootTest.WebEnvironment.MOCK
)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class MarketDataIntegrationTest {

    private static final String DISPOSABLE_DB = "algoforge_disposable_md";
    private static final String DISPOSABLE_INCREMENTAL_DB = "algoforge_disposable_md_inc";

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
    @Autowired private EntityManagerFactory entityManagerFactory;
    @Autowired private MarketDataProperties marketDataProperties;
    @Autowired private TestDeltaTransport testDeltaTransport;

    @Autowired private UserRepository userRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private UserRoleRepository userRoleRepository;
    @Autowired private RolePermissionRepository rolePermissionRepository;
    @Autowired private ExchangeRepository exchangeRepository;
    @Autowired private ExchangeContractSpecRepository contractSpecRepository;
    @Autowired private MarketDataStreamStateRepository streamStateRepository;
    @Autowired private ExchangeConnectionEventRepository connectionEventRepository;

    private MockMvc mockMvc;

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

        tempRoot = Files.createTempDirectory("algoforge-mysql-md-");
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

        Runtime.getRuntime().addShutdownHook(new Thread(MarketDataIntegrationTest::cleanupDisposableMySql));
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
        registry.add("algoforge.market-data.delta-india.min-request-interval-ms", () -> "0");
        registry.add("algoforge.market-data.delta-india.initial-backoff", () -> "0ms");
    }

    @BeforeEach
    void setupEach() {
        this.mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
            .addFilters(springSecurityFilterChain)
            .build();
        this.testDeltaTransport.server().reset();
        this.marketDataProperties.getDeltaIndia().setEnabled(false);
    }

    @Test
    void shouldValidateIncrementalV11ToV14MigrationSchemaChecksumsAndSafetyDefaults() throws Exception {
        // 1. Validate live execution flag stays false and market data defaults to disabled
        assertEquals("false", environment.getProperty("algoforge.exchange.delta-india.enabled"));
        assertFalse(marketDataProperties.getDeltaIndia().isEnabled());

        // 2. Validate V14 entity has zero float/double attributes
        EntityType<MarketDataStreamStateEntity> streamType = entityManagerFactory.getMetamodel()
            .entity(MarketDataStreamStateEntity.class);
        for (Attribute<?, ?> attr : streamType.getAttributes()) {
            Class<?> javaType = attr.getJavaType();
            assertFalse(
                javaType == float.class || javaType == Float.class
                    || javaType == double.class || javaType == Double.class,
                "Unexpected float/double in MarketDataStreamStateEntity." + attr.getName()
            );
        }

        // 3. Validate MySQL schema columns contain zero float/double types in V14 structures
        try (
            Connection conn = DriverManager.getConnection(jdbcUrl(DISPOSABLE_DB), "algoforge_migrator", disposableMigratorPassword);
            PreparedStatement ps = conn.prepareStatement("""
                SELECT COLUMN_NAME, DATA_TYPE
                  FROM INFORMATION_SCHEMA.COLUMNS
                 WHERE TABLE_SCHEMA = ?
                   AND TABLE_NAME IN ('market_data_stream_state', 'exchange_contract_specs')
                   AND DATA_TYPE IN ('float', 'double')
                """)
        ) {
            ps.setString(1, DISPOSABLE_DB);
            try (ResultSet rs = ps.executeQuery()) {
                assertFalse(rs.next(), "V14 must not introduce FLOAT or DOUBLE columns");
            }
        }

        // 4. Verify explicit sequential V11 -> V12 -> V13 -> V14 migration preserves V1-V13 checksums & RBAC catalogue
        String incUrl = jdbcUrl(DISPOSABLE_INCREMENTAL_DB);
        Flyway toV11 = Flyway.configure()
            .dataSource(incUrl, "algoforge_migrator", disposableMigratorPassword)
            .locations("classpath:db/migration")
            .schemas(DISPOSABLE_INCREMENTAL_DB)
            .target("11")
            .cleanDisabled(true)
            .load();
        assertEquals(11, toV11.migrate().migrationsExecuted);

        Flyway toV12 = Flyway.configure()
            .dataSource(incUrl, "algoforge_migrator", disposableMigratorPassword)
            .locations("classpath:db/migration")
            .schemas(DISPOSABLE_INCREMENTAL_DB)
            .target("12")
            .cleanDisabled(true)
            .load();
        assertEquals(1, toV12.migrate().migrationsExecuted);

        Flyway toV13 = Flyway.configure()
            .dataSource(incUrl, "algoforge_migrator", disposableMigratorPassword)
            .locations("classpath:db/migration")
            .schemas(DISPOSABLE_INCREMENTAL_DB)
            .target("13")
            .cleanDisabled(true)
            .load();
        assertEquals(1, toV13.migrate().migrationsExecuted);

        Map<String, Integer> v1To13ChecksumsBefore = readChecksums(incUrl);
        assertEquals(13, v1To13ChecksumsBefore.size());
        assertTrue(v1To13ChecksumsBefore.containsKey("12"));

        Flyway toV14 = Flyway.configure()
            .dataSource(incUrl, "algoforge_migrator", disposableMigratorPassword)
            .locations("classpath:db/migration")
            .schemas(DISPOSABLE_INCREMENTAL_DB)
            .target("14")
            .cleanDisabled(true)
            .load();
        assertEquals(1, toV14.migrate().migrationsExecuted);

        Map<String, Integer> v1To14ChecksumsBefore = readChecksums(incUrl);
        assertEquals(14, v1To14ChecksumsBefore.size());

        Flyway toV15 = Flyway.configure()
            .dataSource(incUrl, "algoforge_migrator", disposableMigratorPassword)
            .locations("classpath:db/migration")
            .schemas(DISPOSABLE_INCREMENTAL_DB)
            .target("15")
            .cleanDisabled(true)
            .load();
        assertEquals(1, toV15.migrate().migrationsExecuted);

        Flyway toV16 = Flyway.configure()
            .dataSource(incUrl, "algoforge_migrator", disposableMigratorPassword)
            .locations("classpath:db/migration")
            .schemas(DISPOSABLE_INCREMENTAL_DB)
            .target("16")
            .cleanDisabled(true)
            .load();
        assertEquals(1, toV16.migrate().migrationsExecuted);

        Flyway toV17 = Flyway.configure()
            .dataSource(incUrl, "algoforge_migrator", disposableMigratorPassword)
            .locations("classpath:db/migration")
            .schemas(DISPOSABLE_INCREMENTAL_DB)
            .target("17")
            .load();
        assertEquals(1, toV17.migrate().migrationsExecuted);

        Map<String, Integer> allChecksumsAfter = readChecksums(incUrl);
        assertEquals(17, allChecksumsAfter.size());
        for (var entry : v1To14ChecksumsBefore.entrySet()) {
            assertEquals(entry.getValue(), allChecksumsAfter.get(entry.getKey()),
                "V" + entry.getKey() + " checksum changed after applying V15!");
        }
        try (
            Connection incConn = DriverManager.getConnection(incUrl, "algoforge_migrator", disposableMigratorPassword);
            Statement incStmt = incConn.createStatement()
        ) {
            try (ResultSet rs = incStmt.executeQuery("SELECT COUNT(*) FROM roles")) {
                assertTrue(rs.next());
                assertEquals(4, rs.getInt(1));
            }
            try (ResultSet rs = incStmt.executeQuery("SELECT COUNT(*) FROM permissions")) {
                assertTrue(rs.next());
                assertEquals(29, rs.getInt(1));
            }
            try (ResultSet rs = incStmt.executeQuery("SELECT COUNT(*) FROM role_permissions")) {
                assertTrue(rs.next());
                assertEquals(60, rs.getInt(1));
            }
        }

        // 5. Verify Delta Exchange India seeded inactive + BTC/ETH/PAXG product IDs 27/3136/123006
        var delta = exchangeRepository.findByExchangeCode("DELTA_INDIA").orElseThrow();
        assertFalse(delta.getIsActive());

        List<ExchangeContractSpecEntity> specs = contractSpecRepository.findActiveSpecsForExchangeAndSymbols(
            "DELTA_INDIA", List.of("BTC", "ETH", "PAXG")
        );
        assertEquals(3, specs.size());
        Map<String, ExchangeContractSpecEntity> bySym = new HashMap<>();
        specs.forEach(s -> bySym.put(s.getInstrument().getSymbol(), s));
        assertEquals(27L, bySym.get("BTC").getExchangeProductId());
        assertEquals("BTCUSD", bySym.get("BTC").getExchangeSymbol());
        assertEquals(3136L, bySym.get("ETH").getExchangeProductId());
        assertEquals("ETHUSD", bySym.get("ETH").getExchangeSymbol());
        assertEquals(123006L, bySym.get("PAXG").getExchangeProductId());
        assertEquals("PAXGUSD", bySym.get("PAXG").getExchangeSymbol());
        assertFalse(bySym.get("BTC").getSpecVerified());
    }

    @Test
    void shouldEnforceRbacFailClosedDisabledStateValidationAndEndToEndMockedSyncFlow() throws Exception {
        String viewerJwt = createAndLogin("md_viewer", "md.viewer@algoforge.test", "MdViewer!2026", RbacConstants.ROLE_VIEWER);
        String riskJwt = createAndLogin("md_risk", "md.risk@algoforge.test", "MdRisk!2026", RbacConstants.ROLE_RISK_OFFICER);
        String opJwt = createAndLogin("md_operator", "md.op@algoforge.test", "MdOp!2026", RbacConstants.ROLE_OPERATOR);
        String adminJwt = createAndLogin("md_admin", "md.admin@algoforge.test", "MdAdmin!2026", RbacConstants.ROLE_ADMIN);

        // 1. Unauthenticated requests -> 401
        mockMvc.perform(get("/api/v1/market-data/status")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/market-data/instruments")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/market-data/tickers")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/market-data/tickers/BTC")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/market-data/instruments/sync")).andExpect(status().isUnauthorized());

        // 2. Disabled state (default): GET /status, /instruments, and /tickers succeed truthfully; single live ticker/sync fail closed with 503
        mockMvc.perform(get("/api/v1/market-data/status")
                .header("Authorization", "Bearer " + viewerJwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.enabled").value(false))
            .andExpect(jsonPath("$.data.liveExecutionEnabled").value(false))
            .andExpect(jsonPath("$.data.overallState").value("DISABLED"))
            .andExpect(jsonPath("$.data.cacheMode").value("DEGRADED_IN_MEMORY"))
            .andExpect(jsonPath("$.data.redisEnabled").value(false))
            .andExpect(jsonPath("$.data.wsRunning").value(false))
            .andExpect(jsonPath("$.data.instruments", hasSize(3)));

        mockMvc.perform(get("/api/v1/market-data/tickers")
                .header("Authorization", "Bearer " + viewerJwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data", hasSize(3)))
            .andExpect(jsonPath("$.data[0].symbol").value("BTC"))
            .andExpect(jsonPath("$.data[0].feedState").value("DISCONNECTED"))
            .andExpect(jsonPath("$.data[0].lastPrice").doesNotExist());

        mockMvc.perform(get("/api/v1/market-data/instruments")
                .header("Authorization", "Bearer " + viewerJwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data", hasSize(3)))
            .andExpect(jsonPath("$.data[0].symbol").value("BTC"))
            .andExpect(jsonPath("$.data[0].exchangeProductId").value(27))
            .andExpect(jsonPath("$.data[0].executionEnabled").value(false))
            .andExpect(jsonPath("$.data[1].symbol").value("ETH"))
            .andExpect(jsonPath("$.data[2].symbol").value("PAXG"));

        mockMvc.perform(get("/api/v1/market-data/tickers/BTC")
                .header("Authorization", "Bearer " + viewerJwt))
            .andExpect(status().isServiceUnavailable())
            .andExpect(jsonPath("$.code").value("MARKET_DATA_DISABLED"));

        mockMvc.perform(get("/api/v1/market-data/candles?symbol=BTC&timeframe=1h")
                .header("Authorization", "Bearer " + riskJwt))
            .andExpect(status().isServiceUnavailable())
            .andExpect(jsonPath("$.code").value("MARKET_DATA_DISABLED"));

        // 3. RBAC separation: VIEWER and RISK_OFFICER cannot trigger POST /instruments/sync (403)
        mockMvc.perform(post("/api/v1/market-data/instruments/sync")
                .header("Authorization", "Bearer " + viewerJwt))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        mockMvc.perform(post("/api/v1/market-data/instruments/sync")
                .header("Authorization", "Bearer " + riskJwt))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        // OPERATOR and ADMIN pass RBAC on /instruments/sync, reaching fail-closed MARKET_DATA_DISABLED (503)
        mockMvc.perform(post("/api/v1/market-data/instruments/sync")
                .header("Authorization", "Bearer " + opJwt))
            .andExpect(status().isServiceUnavailable())
            .andExpect(jsonPath("$.code").value("MARKET_DATA_DISABLED"));

        mockMvc.perform(post("/api/v1/market-data/instruments/sync")
                .header("Authorization", "Bearer " + adminJwt))
            .andExpect(status().isServiceUnavailable())
            .andExpect(jsonPath("$.code").value("MARKET_DATA_DISABLED"));

        // 4. Input boundary validation: reject unknown symbols, bad timeframes, unbounded limits, and non-existent trading routes
        mockMvc.perform(get("/api/v1/market-data/instruments/SOL")
                .header("Authorization", "Bearer " + viewerJwt))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.code").value("UNSUPPORTED_INSTRUMENT"));

        mockMvc.perform(get("/api/v1/market-data/tickers/DOGE")
                .header("Authorization", "Bearer " + viewerJwt))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.code").value("UNSUPPORTED_INSTRUMENT"));

        mockMvc.perform(get("/api/v1/market-data/candles?symbol=BTC&timeframe=7m")
                .header("Authorization", "Bearer " + viewerJwt))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.code").value("INVALID_TIMEFRAME"));

        mockMvc.perform(get("/api/v1/market-data/candles?symbol=BTC&timeframe=1h&limit=5000")
                .header("Authorization", "Bearer " + viewerJwt))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        mockMvc.perform(post("/api/v1/market-data/orders")
                .header("Authorization", "Bearer " + adminJwt))
            .andExpect(status().isNotFound());

        testDeltaTransport.server().verify();

        // 5. Enabled flow with mocked Delta REST responses: sync -> ticker -> candles -> status
        String productsJson = """
            {
              "success": true,
              "result": [
                {
                  "id": 27,
                  "symbol": "BTCUSD",
                  "contract_type": "perpetual_futures",
                  "state": "live",
                  "trading_status": "operational",
                  "tick_size": 0.5,
                  "contract_value": "0.001",
                  "quoting_asset": {"symbol": "USD"},
                  "settling_asset": {"symbol": "USD"}
                },
                {
                  "id": 3136,
                  "symbol": "ETHUSD",
                  "contract_type": "perpetual_futures",
                  "state": "live",
                  "trading_status": "operational",
                  "tick_size": "0.05",
                  "contract_value": 0.01,
                  "quoting_asset": {"symbol": "USD"},
                  "settling_asset": {"symbol": "USD"}
                },
                {
                  "id": 123006,
                  "symbol": "PAXGUSD",
                  "contract_type": "perpetual_futures",
                  "state": "live",
                  "trading_status": "operational",
                  "tick_size": 0.01,
                  "contract_value": 0.001,
                  "quoting_asset": {"symbol": "USD"},
                  "settling_asset": {"symbol": "USD"}
                }
              ]
            }
            """;

        long freshMicros = Instant.now().toEpochMilli() * 1000L;
        String tickerJson = """
            {
              "success": true,
              "result": {
                "symbol": "BTCUSD",
                "product_id": 27,
                "timestamp": %d,
                "close": 94500.5,
                "mark_price": "94498.25",
                "spot_price": "94490.00",
                "mark_change_24h": "2.15",
                "volume": 15200.5,
                "quotes": {"best_bid": "94500.0", "best_ask": "94500.5"}
              }
            }
            """.formatted(freshMicros);

        String candlesJson = """
            {
              "success": true,
              "result": [
                {"time": 1741003200, "open": 94100, "high": 94600, "low": 94050, "close": "94500.5", "volume": 410},
                {"time": 1740999600, "open": 93800, "high": 94200, "low": 93750, "close": "94100.0", "volume": 380}
              ]
            }
            """;

        try {
            marketDataProperties.getDeltaIndia().setEnabled(true);

            testDeltaTransport.server().expect(ExpectedCount.twice(), requestTo("https://api.india.delta.exchange/v2/products"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(headerDoesNotExist("api-key"))
                .andExpect(headerDoesNotExist("signature"))
                .andRespond(withSuccess(productsJson, MediaType.APPLICATION_JSON));

            testDeltaTransport.server().expect(ExpectedCount.once(), requestTo("https://api.india.delta.exchange/v2/tickers/BTCUSD"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(tickerJson, MediaType.APPLICATION_JSON));

            testDeltaTransport.server().expect(ExpectedCount.once(),
                    requestTo("https://api.india.delta.exchange/v2/history/candles?symbol=BTCUSD&resolution=1h&start=1740999600&end=1741006800"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(candlesJson, MediaType.APPLICATION_JSON));

            // First + second sync (verifying idempotency)
            mockMvc.perform(post("/api/v1/market-data/instruments/sync")
                    .header("Authorization", "Bearer " + opJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.verifiedCount").value(3))
                .andExpect(jsonPath("$.data.degradedCount").value(0));

            mockMvc.perform(post("/api/v1/market-data/instruments/sync")
                    .header("Authorization", "Bearer " + opJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.verifiedCount").value(3));

            mockMvc.perform(get("/api/v1/market-data/tickers/BTC")
                    .header("Authorization", "Bearer " + viewerJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.symbol").value("BTC"))
                .andExpect(jsonPath("$.data.exchangeSymbol").value("BTCUSD"))
                .andExpect(jsonPath("$.data.lastPrice").value(94500.5))
                .andExpect(jsonPath("$.data.markPrice").value(94498.25))
                .andExpect(jsonPath("$.data.feedState").value("CONNECTED"))
                .andExpect(jsonPath("$.data.stale").value(false));

            mockMvc.perform(get("/api/v1/market-data/tickers")
                    .header("Authorization", "Bearer " + viewerJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(3)))
                .andExpect(jsonPath("$.data[0].symbol").value("BTC"))
                .andExpect(jsonPath("$.data[0].lastPrice").value(94500.5))
                .andExpect(jsonPath("$.data[0].feedState").value("CONNECTED"))
                .andExpect(jsonPath("$.data[1].symbol").value("ETH"))
                .andExpect(jsonPath("$.data[1].feedState").value("DISCONNECTED"));

            mockMvc.perform(get("/api/v1/market-data/candles")
                    .param("symbol", "BTC")
                    .param("timeframe", "1h")
                    .param("fromUtc", Instant.ofEpochSecond(1740999600L).toString())
                    .param("toUtc", Instant.ofEpochSecond(1741006800L).toString())
                    .header("Authorization", "Bearer " + viewerJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(2)))
                .andExpect(jsonPath("$.data[0].openTimeUtc").value(Instant.ofEpochSecond(1740999600L).toString()))
                .andExpect(jsonPath("$.data[1].openTimeUtc").value(Instant.ofEpochSecond(1741003200L).toString()));

            mockMvc.perform(get("/api/v1/market-data/status")
                    .header("Authorization", "Bearer " + viewerJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.enabled").value(true))
                .andExpect(jsonPath("$.data.liveExecutionEnabled").value(false))
                .andExpect(jsonPath("$.data.overallState").value("CONNECTED"));

            testDeltaTransport.server().verify();

            // Verify persisted DB state after sync + ticker
            assertFalse(exchangeRepository.findByExchangeCode("DELTA_INDIA").orElseThrow().getIsActive());
            List<MarketDataStreamStateEntity> states = streamStateRepository.findByExchangeCodeAndChannelType(
                "DELTA_INDIA", MarketDataChannelType.REST
            );
            assertEquals(3, states.size());
            MarketDataStreamStateEntity btcState = states.stream()
                .filter(s -> "BTC".equals(s.getInstrument().getSymbol()))
                .findFirst()
                .orElseThrow();
            assertEquals(MarketDataStreamStatus.CONNECTED, btcState.getStreamStatus());
            assertEquals(0, new BigDecimal("94500.5").compareTo(btcState.getLatestPrice()));

            List<ExchangeConnectionEventEntity> events = connectionEventRepository
                .findByExchange_IdOrderByOccurredAtUtcDescIdDesc(
                    exchangeRepository.findByExchangeCode("DELTA_INDIA").orElseThrow().getId(),
                    PageRequest.of(0, 10)
                ).getContent();
            assertFalse(events.isEmpty());
            assertEquals(ExchangeChannelType.REST, events.getFirst().getChannelType());
            assertEquals(ExchangeChannelConnectionState.CONNECTED, events.getFirst().getConnectionState());
        } finally {
            marketDataProperties.getDeltaIndia().setEnabled(false);
        }
    }

    private String createAndLogin(String username, String email, String rawPassword, String roleCode) throws Exception {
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

        MvcResult res = mockMvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"identifier":"%s","password":"%s"}
                    """.formatted(username, rawPassword)))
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
                stmt.execute("CREATE DATABASE IF NOT EXISTS " + DISPOSABLE_INCREMENTAL_DB + " CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci");
                stmt.execute("CREATE USER 'algoforge_migrator'@'127.0.0.1' IDENTIFIED BY '" + disposableMigratorPassword + "'");
                for (String db : List.of(DISPOSABLE_DB, DISPOSABLE_INCREMENTAL_DB)) {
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
                Thread.sleep(150);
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
