package com.algoforge;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.entity.AuditLogEntity;
import com.algoforge.entity.PermissionEntity;
import com.algoforge.entity.RefreshTokenEntity;
import com.algoforge.entity.RoleEntity;
import com.algoforge.entity.RolePermissionEntity;
import com.algoforge.entity.RolePermissionId;
import com.algoforge.entity.SecurityEventEntity;
import com.algoforge.entity.UserEntity;
import com.algoforge.entity.UserRoleEntity;
import com.algoforge.entity.UserRoleId;
import com.algoforge.enums.AccountStatus;
import com.algoforge.repository.AuditLogRepository;
import com.algoforge.repository.PermissionRepository;
import com.algoforge.repository.RefreshTokenRepository;
import com.algoforge.repository.RolePermissionRepository;
import com.algoforge.repository.RoleRepository;
import com.algoforge.repository.SecurityEventRepository;
import com.algoforge.repository.UserRepository;
import com.algoforge.repository.UserRoleRepository;
import com.algoforge.repository.UserSessionRepository;
import com.algoforge.service.identity.RbacConstants;
import com.algoforge.service.identity.RbacService;
import com.algoforge.service.identity.TokenCryptoSupport;
import jakarta.servlet.Filter;
import java.io.IOException;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.DriverManager;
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
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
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
 * End-to-end isolated MySQL 8.0.46 verification of Phase 16.4.2.2 identity, registration,
 * BCrypt verification, HS256 JWT access tokens, refresh rotation &amp; reuse detection,
 * concurrent refresh locking, logout/account lifecycle revocation, UUIDv7 refresh tokens (F-07),
 * RBAC enforcement, and zero plaintext password/token leakage. Never touches algoforge_dev.
 */
@SpringBootTest(
    classes = AlgoForgeApplication.class,
    webEnvironment = SpringBootTest.WebEnvironment.MOCK
)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class IdentityAndAuthIntegrationTest {

    private static final String DISPOSABLE_DB = "algoforge_disposable_test";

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

    @Autowired private UserRepository userRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private PermissionRepository permissionRepository;
    @Autowired private UserRoleRepository userRoleRepository;
    @Autowired private RolePermissionRepository rolePermissionRepository;
    @Autowired private UserSessionRepository userSessionRepository;
    @Autowired private RefreshTokenRepository refreshTokenRepository;
    @Autowired private SecurityEventRepository securityEventRepository;
    @Autowired private AuditLogRepository auditLogRepository;
    @Autowired private RbacService rbacService;

    private MockMvc mockMvc;

    @BeforeAll
    static void startDisposableMySql() throws Exception {
        previousDefaultTimeZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));

        disposableRuntimePassword = generateEphemeralSecret(24);
        disposableMigratorPassword = generateEphemeralSecret(24);
        ephemeralJwtSecret = generateEphemeralSecret(48);

        tempRoot = Files.createTempDirectory("algoforge-mysql-auth-");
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

        Runtime.getRuntime().addShutdownHook(new Thread(IdentityAndAuthIntegrationTest::cleanupDisposableMySql));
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
        String runtimeUrl = "jdbc:mysql://127.0.0.1:" + ephemeralPort + "/" + DISPOSABLE_DB
            + "?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC&connectionTimeZone=UTC&characterEncoding=UTF-8";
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
        registry.add("algoforge.security.lockout.max-failed-attempts", () -> "3");
    }

    @BeforeEach
    void setupMvcAndSeedRbacCatalog() {
        this.mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
            .addFilters(springSecurityFilterChain)
            .build();
        seedDisposableRbacCatalogIfAbsent();
    }

    private void seedDisposableRbacCatalogIfAbsent() {
        RoleEntity viewer = ensureRole(RbacConstants.ROLE_VIEWER, "Viewer", "Read-only default role");
        RoleEntity operator = ensureRole(RbacConstants.ROLE_OPERATOR, "Operator", "Trading operator");
        RoleEntity riskOfficer = ensureRole(RbacConstants.ROLE_RISK_OFFICER, "Risk Officer", "Risk oversight");
        RoleEntity admin = ensureRole(RbacConstants.ROLE_ADMIN, "Administrator", "Platform admin");

        PermissionEntity permPortfolioRead = ensurePerm(RbacConstants.PERM_PORTFOLIO_READ, "PORTFOLIO", "Read portfolios");
        PermissionEntity permRiskEdit = ensurePerm(RbacConstants.PERM_RISK_EDIT, "RISK", "Edit risk config");
        PermissionEntity permLiveApprove = ensurePerm(RbacConstants.PERM_LIVE_APPROVE, "STRATEGY", "Approve live deployments");
        PermissionEntity permUserManage = ensurePerm(RbacConstants.PERM_USER_MANAGE, "IDENTITY", "Manage user roles & lifecycle");
        PermissionEntity permAuditRead = ensurePerm(RbacConstants.PERM_AUDIT_READ, "AUDIT", "Read security & audit logs");

        linkRolePerm(viewer, permPortfolioRead);
        linkRolePerm(operator, permPortfolioRead);
        linkRolePerm(riskOfficer, permPortfolioRead);
        linkRolePerm(riskOfficer, permRiskEdit);
        linkRolePerm(admin, permPortfolioRead);
        linkRolePerm(admin, permRiskEdit);
        linkRolePerm(admin, permLiveApprove);
        linkRolePerm(admin, permUserManage);
        linkRolePerm(admin, permAuditRead);
    }

    private RoleEntity ensureRole(String code, String name, String desc) {
        return roleRepository.findByRoleCode(code).orElseGet(() -> {
            RoleEntity role = new RoleEntity();
            role.setExternalUuid(UuidV7Generator.generate());
            role.setRoleCode(code);
            role.setRoleName(name);
            role.setDescription(desc);
            role.setIsSystemRole(true);
            return roleRepository.saveAndFlush(role);
        });
    }

    private PermissionEntity ensurePerm(String code, String category, String desc) {
        return permissionRepository.findByPermCode(code).orElseGet(() -> {
            PermissionEntity perm = new PermissionEntity();
            perm.setExternalUuid(UuidV7Generator.generate());
            perm.setPermCode(code);
            perm.setCategory(category);
            perm.setDescription(desc);
            return permissionRepository.saveAndFlush(perm);
        });
    }

    private void linkRolePerm(RoleEntity role, PermissionEntity perm) {
        RolePermissionId id = new RolePermissionId(role.getId(), perm.getId());
        if (!rolePermissionRepository.existsById(id)) {
            RolePermissionEntity rp = new RolePermissionEntity();
            rp.setId(id);
            rp.setRole(role);
            rp.setPermission(perm);
            rolePermissionRepository.saveAndFlush(rp);
        }
    }

    @Test
    void shouldRegisterLoginRotateDetectReuseLogoutAndAuditWithoutPlaintextLeakage() throws Exception {
        String rawPassword = "AuthIntegration!2026";
        String registerBody = """
            {
              "email": "Alice.Trader@AlgoForge.Test",
              "username": "alice_trader",
              "password": "%s",
              "displayName": "Alice Trader",
              "roles": ["ADMIN"]
            }
            """.formatted(rawPassword);

        // 1. Self-registration assigns VIEWER only (ignoring extra "roles":["ADMIN"] JSON field)
        MvcResult regResult = mockMvc.perform(post("/api/v1/auth/register")
                .header("X-Correlation-Id", "corr-reg-1")
                .contentType(MediaType.APPLICATION_JSON)
                .content(registerBody))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data.email").value("alice.trader@algoforge.test"))
            .andExpect(jsonPath("$.data.roles[0]").value("VIEWER"))
            .andExpect(jsonPath("$.data.roles.length()").value(1))
            .andExpect(jsonPath("$.data.password").doesNotExist())
            .andExpect(jsonPath("$.data.passwordHash").doesNotExist())
            .andReturn();

        String aliceUuid = objectMapper.readTree(regResult.getResponse().getContentAsString())
            .path("data").path("externalUuid").asString();

        // 2. Duplicate registration returns 409 Conflict
        mockMvc.perform(post("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(registerBody))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("DUPLICATE_RESOURCE"));

        // 3. Stored user password is BCrypt hashed cleanly
        UserEntity storedAlice = userRepository.findByUsername("alice_trader").orElseThrow();
        assertTrue(passwordEncoder.matches(rawPassword, storedAlice.getPasswordHash()));
        assertNotEquals(rawPassword, storedAlice.getPasswordHash());

        // 4. Successful login returns JWT + opaque refresh token + UUIDv7 externalId
        MvcResult loginResult = mockMvc.perform(post("/api/v1/auth/login")
                .header("User-Agent", "AlgoForgeTestClient/1.0")
                .header("X-Correlation-Id", "corr-login-1")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"identifier":"alice_trader","password":"%s"}
                    """.formatted(rawPassword)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.tokenType").value("Bearer"))
            .andExpect(jsonPath("$.data.accessToken").isString())
            .andExpect(jsonPath("$.data.refreshToken").isString())
            .andExpect(jsonPath("$.data.refreshTokenExternalUuid").isString())
            .andReturn();

        JsonNode loginData = objectMapper.readTree(loginResult.getResponse().getContentAsString()).path("data");
        String accessToken1 = loginData.path("accessToken").asString();
        String refreshToken1 = loginData.path("refreshToken").asString();
        UUID refreshUuid1 = UUID.fromString(loginData.path("refreshTokenExternalUuid").asString());
        assertEquals(7, refreshUuid1.version());

        // Stored refresh token in DB contains SHA-256 hash only + UUIDv7 externalUuid (F-07)
        RefreshTokenEntity dbToken1 = refreshTokenRepository.findByTokenHash(
            TokenCryptoSupport.sha256Hex(refreshToken1)
        ).orElseThrow();
        assertEquals(refreshUuid1, dbToken1.getExternalUuid());
        assertNotEquals(refreshToken1, dbToken1.getTokenHash());

        // Authenticated /me succeeds with Bearer JWT; tampered JWT returns 401
        mockMvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + accessToken1))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.username").value("alice_trader"));

        mockMvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + accessToken1 + "tamper"))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));

        // 8. Refresh rotation returns successor token and revokes T1
        MvcResult refreshRes = mockMvc.perform(post("/api/v1/auth/refresh")
                .header("X-Correlation-Id", "corr-ref-1")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"refreshToken":"%s"}
                    """.formatted(refreshToken1)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.refreshToken").isString())
            .andReturn();

        JsonNode refData = objectMapper.readTree(refreshRes.getResponse().getContentAsString()).path("data");
        String refreshToken2 = refData.path("refreshToken").asString();
        assertNotEquals(refreshToken1, refreshToken2);
        UUID refreshUuid2 = UUID.fromString(refData.path("refreshTokenExternalUuid").asString());
        assertEquals(7, refreshUuid2.version());

        RefreshTokenEntity dbToken1After = refreshTokenRepository.findByTokenHash(
            TokenCryptoSupport.sha256Hex(refreshToken1)
        ).orElseThrow();
        assertNotNull(dbToken1After.getRevokedAtUtc());
        assertNotNull(dbToken1After.getReplacedBy());

        // 9 & 10. Re-presenting old T1 triggers reuse detection and revokes T2 + session
        mockMvc.perform(post("/api/v1/auth/refresh")
                .header("X-Correlation-Id", "corr-reuse-1")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"refreshToken":"%s"}
                    """.formatted(refreshToken1)))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("REFRESH_TOKEN_REUSE_DETECTED"));

        // T2 in same family is now revoked as well
        RefreshTokenEntity dbToken2AfterReuse = refreshTokenRepository.findByTokenHash(
            TokenCryptoSupport.sha256Hex(refreshToken2)
        ).orElseThrow();
        assertNotNull(dbToken2AfterReuse.getRevokedAtUtc());

        mockMvc.perform(post("/api/v1/auth/refresh")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"refreshToken":"%s"}
                    """.formatted(refreshToken2)))
            .andExpect(status().isUnauthorized());

        // Access token from compromised/revoked session is also immediately rejected
        mockMvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + accessToken1))
            .andExpect(status().isUnauthorized());

        // 12. Fresh login -> logout revokes session & refresh token
        MvcResult login2Res = mockMvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"identifier":"alice_trader","password":"%s"}
                    """.formatted(rawPassword)))
            .andExpect(status().isOk())
            .andReturn();
        JsonNode login2Data = objectMapper.readTree(login2Res.getResponse().getContentAsString()).path("data");
        String access2 = login2Data.path("accessToken").asString();
        String refresh2 = login2Data.path("refreshToken").asString();

        mockMvc.perform(post("/api/v1/auth/logout")
                .header("Authorization", "Bearer " + access2)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"refreshToken":"%s"}
                    """.formatted(refresh2)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("LOGGED_OUT"));

        mockMvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + access2))
            .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/auth/refresh")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"refreshToken":"%s"}
                    """.formatted(refresh2)))
            .andExpect(status().isUnauthorized());

        // 16 & 17. Security & Audit logs exist cleanly with ZERO raw passwords/tokens
        List<SecurityEventEntity> secEvents = securityEventRepository
            .findByUser_IdOrderByOccurredAtUtcDescIdDesc(storedAlice.getId(), PageRequest.of(0, 50))
            .getContent();
        assertTrue(secEvents.stream().anyMatch(e -> "USER_REGISTERED".equals(e.getSecurityEventType())));
        assertTrue(secEvents.stream().anyMatch(e -> "LOGIN_SUCCESS".equals(e.getSecurityEventType())));
        assertTrue(secEvents.stream().anyMatch(e -> "TOKEN_REFRESHED".equals(e.getSecurityEventType())));
        assertTrue(secEvents.stream().anyMatch(e -> "REFRESH_TOKEN_REUSE_DETECTED".equals(e.getSecurityEventType())));
        assertTrue(secEvents.stream().anyMatch(e -> "LOGOUT".equals(e.getSecurityEventType())));

        for (SecurityEventEntity ev : secEvents) {
            assertFalse(ev.getDetail().contains(rawPassword));
            assertFalse(ev.getDetail().contains(refreshToken1));
            assertFalse(ev.getDetail().contains(accessToken1));
        }

        List<AuditLogEntity> audits = auditLogRepository
            .findByActorUser_IdOrderByOccurredAtUtcDescIdDesc(storedAlice.getId(), PageRequest.of(0, 50))
            .getContent();
        assertFalse(audits.isEmpty());
        for (AuditLogEntity al : audits) {
            assertFalse(al.getActionSummary().contains(rawPassword));
            if (al.getAfterStateJson() != null) {
                assertFalse(al.getAfterStateJson().contains(rawPassword));
                assertFalse(al.getAfterStateJson().contains(refreshToken1));
            }
        }
        assertNotNull(aliceUuid);
    }

    @Test
    void shouldPreventParallelRefreshFromIssuingTwoValidTokens() throws Exception {
        String rawPass = "ConcurrentPass!2026";
        mockMvc.perform(post("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"email":"concur@algoforge.test","username":"concur_user","password":"%s","displayName":"Concur User"}
                    """.formatted(rawPass)))
            .andExpect(status().isCreated());

        MvcResult loginRes = mockMvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"identifier":"concur_user","password":"%s"}
                    """.formatted(rawPass)))
            .andExpect(status().isOk())
            .andReturn();
        String refreshToken = objectMapper.readTree(loginRes.getResponse().getContentAsString())
            .path("data").path("refreshToken").asString();

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        Callable<Integer> task = () -> {
            ready.countDown();
            start.await(5, TimeUnit.SECONDS);
            return mockMvc.perform(post("/api/v1/auth/refresh")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                        {"refreshToken":"%s"}
                        """.formatted(refreshToken)))
                .andReturn()
                .getResponse()
                .getStatus();
        };

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<Integer> f1 = pool.submit(task);
            Future<Integer> f2 = pool.submit(task);
            assertTrue(ready.await(5, TimeUnit.SECONDS));
            start.countDown();

            int s1 = f1.get(15, TimeUnit.SECONDS);
            int s2 = f2.get(15, TimeUnit.SECONDS);
            assertEquals(1, (s1 == 200 ? 1 : 0) + (s2 == 200 ? 1 : 0));
            assertEquals(1, (s1 == 403 ? 1 : 0) + (s2 == 403 ? 1 : 0));
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void shouldEnforceInvalidCredentialLockoutGenericErrorsRbacAndAccountLifecycle() throws Exception {
        String viewerPass = "ViewerPassphrase!2026";
        MvcResult viewerReg = mockMvc.perform(post("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"email":"bob.viewer@algoforge.test","username":"bob_viewer","password":"%s","displayName":"Bob Viewer"}
                    """.formatted(viewerPass)))
            .andExpect(status().isCreated())
            .andReturn();
        String viewerUuid = objectMapper.readTree(viewerReg.getResponse().getContentAsString())
            .path("data").path("externalUuid").asString();

        // Provision an ADMIN user directly in isolated disposable DB
        String adminPass = "AdminSecretPass!2026";
        UserEntity adminUser = new UserEntity();
        adminUser.setExternalUuid(UuidV7Generator.generate());
        adminUser.setEmail("sysadmin@algoforge.test");
        adminUser.setUsername("sysadmin");
        adminUser.setPasswordHash(passwordEncoder.encode(adminPass));
        adminUser.setDisplayName("Sys Admin");
        adminUser.setAccountStatus(AccountStatus.ACTIVE);
        adminUser = userRepository.saveAndFlush(adminUser);

        RoleEntity adminRole = roleRepository.findByRoleCode(RbacConstants.ROLE_ADMIN).orElseThrow();
        UserRoleEntity adminGrant = new UserRoleEntity();
        adminGrant.setId(new UserRoleId(adminUser.getId(), adminRole.getId()));
        adminGrant.setUser(adminUser);
        adminGrant.setRole(adminRole);
        adminGrant.setGrantedAtUtc(Instant.now());
        userRoleRepository.saveAndFlush(adminGrant);

        MvcResult adminLogin = mockMvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"identifier":"sysadmin","password":"%s"}
                    """.formatted(adminPass)))
            .andExpect(status().isOk())
            .andReturn();
        String adminJwt = objectMapper.readTree(adminLogin.getResponse().getContentAsString())
            .path("data").path("accessToken").asString();

        MvcResult viewerLogin = mockMvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"identifier":"bob_viewer","password":"%s"}
                    """.formatted(viewerPass)))
            .andExpect(status().isOk())
            .andReturn();
        String viewerJwt = objectMapper.readTree(viewerLogin.getResponse().getContentAsString())
            .path("data").path("accessToken").asString();

        // 13 & 14. RBAC deny for VIEWER vs allow for ADMIN; reject privileged self-registration
        mockMvc.perform(post("/api/v1/admin/users/" + viewerUuid + "/roles")
                .header("Authorization", "Bearer " + viewerJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"roleCode":"ADMIN"}
                    """))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        var privilegedProps = new com.algoforge.config.AuthSecurityProperties();
        privilegedProps.getRegistration().setDefaultRole("ADMIN");
        RbacService misconfiguredRbac = new RbacService(
            userRepository, roleRepository, permissionRepository, userRoleRepository,
            rolePermissionRepository, userSessionRepository, refreshTokenRepository,
            null, privilegedProps, java.time.Clock.systemUTC()
        );
        assertThrows(BusinessRuleViolationException.class, misconfiguredRbac::resolveDefaultRegistrationRole);

        // Admin disables Bob -> active JWT rejected, login rejected
        mockMvc.perform(post("/api/v1/admin/users/" + viewerUuid + "/disable")
                .header("Authorization", "Bearer " + adminJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"reason":"Compliance hold"}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.accountStatus").value("DISABLED"));

        mockMvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + viewerJwt))
            .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"identifier":"bob_viewer","password":"%s"}
                    """.formatted(viewerPass)))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("ACCOUNT_DISABLED"));

        // Admin reactivates Bob -> invalid credentials 3x triggers auto-lockout
        mockMvc.perform(post("/api/v1/admin/users/" + viewerUuid + "/activate")
                .header("Authorization", "Bearer " + adminJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"reason":"Verified"}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.accountStatus").value("ACTIVE"));

        // Generic failure messages match across missing user vs wrong password
        String missingMsg = mockMvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"identifier":"no_such_user","password":"WrongPassword!"}
                    """))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.message", not(containsString("unknown"))))
            .andReturn().getResponse().getContentAsString();

        for (int i = 0; i < 3; i++) {
            String wrongMsg = mockMvc.perform(post("/api/v1/auth/login")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                        {"identifier":"bob_viewer","password":"WrongPassword!"}
                        """))
                .andExpect(status().isUnauthorized())
                .andReturn().getResponse().getContentAsString();
            assertEquals(
                objectMapper.readTree(missingMsg).path("message").asString(),
                objectMapper.readTree(wrongMsg).path("message").asString()
            );
        }

        // Bob is now LOCKED after 3 failed attempts -> valid password is rejected
        mockMvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"identifier":"bob_viewer","password":"%s"}
                    """.formatted(viewerPass)))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("ACCOUNT_LOCKED"));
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
            throw new IllegalStateException("Interrupted during auth integration test", e);
        }
    }
}
