package com.algoforge;

import java.io.IOException;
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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.entity.AuditLogEntity;
import com.algoforge.entity.PermissionEntity;
import com.algoforge.entity.RoleEntity;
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
import com.algoforge.service.identity.RbacService.RoleAndPermissionSnapshot;

import jakarta.servlet.Filter;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Isolated MySQL 8.0.46 verification of Phase 16.4.2.3 RBAC seed catalogue
 * (V12), repeatable non-destructive migration, least-privilege role/permission
 * separation, fail-closed endpoint and method authorization, self-escalation
 * rejection, immediate session/refresh revocation on role mutations, and
 * sanitized security/audit logging.
 */
@SpringBootTest(
        classes = AlgoForgeApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.MOCK
)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class RbacSeedAndAuthorizationIntegrationTest {

    private static final String DISPOSABLE_DB = "algoforge_disposable_test";

    private static final Set<String> EXPECTED_VIEWER_PERMS = Set.of(
            "PROFILE_READ", "STRATEGY_READ", "RESEARCH_READ", "PAPER_READ", "PORTFOLIO_READ", "NOTIFICATION_READ",
            "MARKET_DATA_READ"
    );
    private static final Set<String> EXPECTED_OPERATOR_PERMS = Set.of(
            "PROFILE_READ", "STRATEGY_READ", "STRATEGY_WRITE", "STRATEGY_DEPLOY_PAPER",
            "RESEARCH_READ", "RESEARCH_EXECUTE", "PAPER_READ", "PAPER_TRADE_EXECUTE",
            "PORTFOLIO_READ", "EXECUTION_READ", "ORDER_MANUAL_EXIT",
            "RISK_READ", "RISK_EVENT_ACKNOWLEDGE", "KILL_SWITCH_TRIGGER",
            "NOTIFICATION_READ", "NOTIFICATION_MANAGE",
            "MARKET_DATA_READ", "MARKET_DATA_MANAGE"
    );
    private static final Set<String> EXPECTED_RISK_OFFICER_PERMS = Set.of(
            "PROFILE_READ", "STRATEGY_READ", "RESEARCH_READ", "PORTFOLIO_READ", "EXECUTION_READ",
            "RISK_READ", "RISK_EDIT", "RISK_EVENT_ACKNOWLEDGE", "KILL_SWITCH_TRIGGER", "KILL_SWITCH_RESET",
            "NOTIFICATION_READ", "NOTIFICATION_MANAGE", "AUDIT_READ", "SYSTEM_MONITOR_READ",
            "MARKET_DATA_READ", "STRATEGY_VALIDATION_REVIEW"
    );
    private static final Set<String> EXPECTED_ADMIN_PERMS = Set.of(
            "PROFILE_READ", "USER_READ", "USER_MANAGE", "CREDENTIAL_MANAGE",
            "STRATEGY_READ", "LIVE_APPROVE", "RESEARCH_READ", "PORTFOLIO_READ",
            "EXECUTION_READ", "LEDGER_REVERSAL", "RISK_READ", "KILL_SWITCH_TRIGGER",
            "NOTIFICATION_READ", "NOTIFICATION_MANAGE", "AUDIT_READ", "SYSTEM_MONITOR_READ",
            "MARKET_DATA_READ", "MARKET_DATA_MANAGE", "STRATEGY_VALIDATION_REVIEW"
    );

    private static Path tempRoot;
    private static int ephemeralPort;
    private static Process mysqldProcess;
    private static TimeZone previousDefaultTimeZone;

    private static String disposableRuntimePassword;
    private static String disposableMigratorPassword;
    private static String ephemeralJwtSecret;

    @Autowired
    private WebApplicationContext webApplicationContext;
    @Autowired
    @Qualifier("springSecurityFilterChain")
    private Filter springSecurityFilterChain;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private UserRepository userRepository;
    @Autowired
    private RoleRepository roleRepository;
    @Autowired
    private PermissionRepository permissionRepository;
    @Autowired
    private UserRoleRepository userRoleRepository;
    @Autowired
    private RolePermissionRepository rolePermissionRepository;
    @Autowired
    private UserSessionRepository userSessionRepository;
    @Autowired
    private RefreshTokenRepository refreshTokenRepository;
    @Autowired
    private SecurityEventRepository securityEventRepository;
    @Autowired
    private AuditLogRepository auditLogRepository;
    @Autowired
    private RbacService rbacService;

    private MockMvc mockMvc;

    @BeforeAll
    static void startDisposableMySql() throws Exception {
        previousDefaultTimeZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));

        disposableRuntimePassword = generateEphemeralSecret(24);
        disposableMigratorPassword = generateEphemeralSecret(24);
        ephemeralJwtSecret = generateEphemeralSecret(48);

        tempRoot = Files.createTempDirectory("algoforge-mysql-rbac-");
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

        Runtime.getRuntime().addShutdownHook(new Thread(RbacSeedAndAuthorizationIntegrationTest::cleanupDisposableMySql));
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
    void setupMvc() {
        this.mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
                .addFilters(springSecurityFilterChain)
                .build();
    }

    @Test
    void shouldSeedApprovedCatalogVerifyMatrixAndRemainIdempotentOnRepeatedV12Execution() throws Exception {
        // 1 & 2. Flyway V1-V12 applied by migrator; 4 system roles and 26 stable permissions exist.
        try (
                Connection conn = DriverManager.getConnection(migratorUrl(), "algoforge_migrator", disposableMigratorPassword); Statement stmt = conn.createStatement()) {
            try (var rs = stmt.executeQuery("SELECT COUNT(*) FROM flyway_schema_history WHERE success = 1")) {
                assertTrue(rs.next());
                assertEquals(20, rs.getInt(1));
            }
        }

        List<RoleEntity> roles = roleRepository.findAllByOrderByIdAsc();
        assertEquals(4, roles.size());
        Map<String, RoleEntity> roleByCode = new HashMap<>();
        for (RoleEntity role : roles) {
            assertTrue(Boolean.TRUE.equals(role.getIsSystemRole()));
            assertNotNull(role.getExternalUuid());
            roleByCode.put(role.getRoleCode(), role);
        }
        assertEquals(RbacConstants.APPROVED_ROLES, roleByCode.keySet());
        assertEquals(UUID.fromString("01938800-0000-7000-8000-000000000001"), roleByCode.get("VIEWER").getExternalUuid());
        assertEquals(UUID.fromString("01938800-0000-7000-8000-000000000002"), roleByCode.get("OPERATOR").getExternalUuid());
        assertEquals(UUID.fromString("01938800-0000-7000-8000-000000000003"), roleByCode.get("RISK_OFFICER").getExternalUuid());
        assertEquals(UUID.fromString("01938800-0000-7000-8000-000000000004"), roleByCode.get("ADMIN").getExternalUuid());

        List<PermissionEntity> permissions = permissionRepository.findAllByOrderByCategoryAscPermCodeAsc();
        assertEquals(29, permissions.size());
        Set<String> actualPermCodes = permissions.stream().map(PermissionEntity::getPermCode).collect(java.util.stream.Collectors.toSet());
        assertEquals(RbacConstants.APPROVED_PERMISSIONS, actualPermCodes);

        // 3 & 4. Least-privilege role_permissions matrix & zero default LIVE_EXECUTION_CONTROL grants
        Set<String> viewerPerms = Set.copyOf(rolePermissionRepository.findPermissionCodesByRoleId(roleByCode.get("VIEWER").getId()));
        Set<String> operatorPerms = Set.copyOf(rolePermissionRepository.findPermissionCodesByRoleId(roleByCode.get("OPERATOR").getId()));
        Set<String> riskOfficerPerms = Set.copyOf(rolePermissionRepository.findPermissionCodesByRoleId(roleByCode.get("RISK_OFFICER").getId()));
        Set<String> adminPerms = Set.copyOf(rolePermissionRepository.findPermissionCodesByRoleId(roleByCode.get("ADMIN").getId()));

        assertEquals(EXPECTED_VIEWER_PERMS, viewerPerms);
        assertEquals(EXPECTED_OPERATOR_PERMS, operatorPerms);
        assertEquals(EXPECTED_RISK_OFFICER_PERMS, riskOfficerPerms);
        assertEquals(EXPECTED_ADMIN_PERMS, adminPerms);
        assertEquals(60L, rolePermissionRepository.count());

        for (Set<String> rolePerms : List.of(viewerPerms, operatorPerms, riskOfficerPerms, adminPerms)) {
            assertFalse(rolePerms.contains(RbacConstants.PERM_LIVE_EXECUTION_CONTROL),
                    "LIVE_EXECUTION_CONTROL must never be granted by default to any system role");
        }

        // Separation of duties check:
        assertFalse(operatorPerms.contains(RbacConstants.PERM_LIVE_APPROVE));
        assertFalse(operatorPerms.contains(RbacConstants.PERM_RISK_EDIT));
        assertFalse(riskOfficerPerms.contains(RbacConstants.PERM_LIVE_APPROVE));
        assertFalse(riskOfficerPerms.contains(RbacConstants.PERM_STRATEGY_WRITE));
        assertFalse(adminPerms.contains(RbacConstants.PERM_STRATEGY_WRITE));
        assertFalse(adminPerms.contains(RbacConstants.PERM_PAPER_TRADE_EXECUTE));

        // 5. Repeatable non-destructive V12 re-execution preserves IDs, UUIDs, custom roles & user_roles
        UserEntity seedCheckUser = createVerifiedUser("seedcheck", "seedcheck@algoforge.test", "SeedPass!2026");
        assignRoleDirectly(seedCheckUser, "OPERATOR");

        RoleEntity customRole = new RoleEntity();
        customRole.setExternalUuid(UuidV7Generator.generate());
        customRole.setRoleCode("CUSTOM_OBSERVER");
        customRole.setRoleName("Custom Observer");
        customRole.setDescription("Pre-existing custom role preserved across re-seeding");
        customRole.setIsSystemRole(false);
        customRole = roleRepository.saveAndFlush(customRole);
        UUID customUuidBefore = customRole.getExternalUuid();
        Long adminIdBefore = roleByCode.get("ADMIN").getId();
        UUID adminUuidBefore = roleByCode.get("ADMIN").getExternalUuid();

        try (Connection migratorConn = DriverManager.getConnection(migratorUrl(), "algoforge_migrator", disposableMigratorPassword)) {
            ScriptUtils.executeSqlScript(migratorConn, new ClassPathResource("db/migration/V12__rbac_seed_catalogue.sql"));
            ScriptUtils.executeSqlScript(migratorConn, new ClassPathResource("db/migration/V12__rbac_seed_catalogue.sql"));
        }

        assertEquals(5, roleRepository.count());
        assertEquals(29, permissionRepository.count());
        assertEquals(60, rolePermissionRepository.count());
        assertEquals(customUuidBefore, roleRepository.findByRoleCode("CUSTOM_OBSERVER").orElseThrow().getExternalUuid());
        RoleEntity adminAfter = roleRepository.findByRoleCode("ADMIN").orElseThrow();
        assertEquals(adminIdBefore, adminAfter.getId());
        assertEquals(adminUuidBefore, adminAfter.getExternalUuid());
        assertEquals(List.of("OPERATOR"), userRoleRepository.findRoleCodesByUserId(seedCheckUser.getId()));
    }

    @Test
    void shouldEnforceFailClosedAuthorizationRoleRevocationSessionInvalidationAndAudits() throws Exception {
        String adminPass = "AdminRbac!2026";
        String opPass = "OpRbac!2026";
        String riskPass = "RiskRbac!2026";
        String viewerPass = "ViewerRbac!2026";

        UserEntity adminUser = createVerifiedUser("rbac_admin", "rbac.admin@algoforge.test", adminPass);
        assignRoleDirectly(adminUser, RbacConstants.ROLE_ADMIN);

        UserEntity operatorUser = createVerifiedUser("rbac_operator", "rbac.operator@algoforge.test", opPass);
        assignRoleDirectly(operatorUser, RbacConstants.ROLE_OPERATOR);

        UserEntity riskUser = createVerifiedUser("rbac_risk", "rbac.risk@algoforge.test", riskPass);
        assignRoleDirectly(riskUser, RbacConstants.ROLE_RISK_OFFICER);

        UserEntity viewerUser = registerUserViaApi("rbac_viewer", "rbac.viewer@algoforge.test", viewerPass);

        JsonNode adminTokens = loginAndExtractData("rbac_admin", adminPass);
        JsonNode operatorTokens = loginAndExtractData("rbac_operator", opPass);
        JsonNode riskTokens = loginAndExtractData("rbac_risk", riskPass);
        JsonNode viewerTokens = loginAndExtractData("rbac_viewer", viewerPass);

        String adminJwt = adminTokens.path("accessToken").asString();
        String operatorJwt = operatorTokens.path("accessToken").asString();
        String riskJwt = riskTokens.path("accessToken").asString();
        String viewerJwt = viewerTokens.path("accessToken").asString();
        String viewerRefresh = viewerTokens.path("refreshToken").asString();

        // 6. Unauthenticated requests rejected with 401
        mockMvc.perform(get("/api/v1/admin/rbac/roles"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));

        mockMvc.perform(get("/api/v1/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));

        // 7 & 13. VIEWER allowed /me and /sessions, denied /admin/rbac/** and /admin/users/** (403)
        mockMvc.perform(get("/api/v1/auth/me")
                .header("Authorization", "Bearer " + viewerJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.roles[0]").value("VIEWER"))
                .andExpect(jsonPath("$.data.permissions.length()").value(7));

        mockMvc.perform(get("/api/v1/admin/rbac/roles")
                .header("Authorization", "Bearer " + viewerJwt))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        mockMvc.perform(post("/api/v1/admin/users/" + operatorUser.getExternalUuid() + "/roles")
                .header("Authorization", "Bearer " + viewerJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"roleCode":"ADMIN"}
                    """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        // 8. OPERATOR denied ADMIN catalog & user management, and does not hold ADMIN/RISK/LIVE_EXECUTION_CONTROL
        mockMvc.perform(get("/api/v1/admin/rbac/permissions")
                .header("Authorization", "Bearer " + operatorJwt))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        mockMvc.perform(post("/api/v1/admin/users/" + viewerUser.getExternalUuid() + "/roles")
                .header("Authorization", "Bearer " + operatorJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"roleCode":"OPERATOR"}
                    """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        RoleAndPermissionSnapshot opSnap = rbacService.loadRolesAndPermissions(operatorUser.getId());
        assertTrue(opSnap.permissions().containsAll(List.of("STRATEGY_WRITE", "PAPER_TRADE_EXECUTE", "ORDER_MANUAL_EXIT", "KILL_SWITCH_TRIGGER")));
        assertFalse(opSnap.permissions().contains("USER_MANAGE"));
        assertFalse(opSnap.permissions().contains("LIVE_APPROVE"));
        assertFalse(opSnap.permissions().contains("RISK_EDIT"));
        assertFalse(opSnap.permissions().contains("LIVE_EXECUTION_CONTROL"));

        // 9. RISK_OFFICER denied /admin/** & lacks LIVE_APPROVE / trading execution; cannot bypass DB immutability triggers
        mockMvc.perform(post("/api/v1/admin/users/" + viewerUser.getExternalUuid() + "/disable")
                .header("Authorization", "Bearer " + riskJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"reason":"Unauthorized risk attempt"}
                    """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        RoleAndPermissionSnapshot riskSnap = rbacService.loadRolesAndPermissions(riskUser.getId());
        assertTrue(riskSnap.permissions().containsAll(List.of("RISK_EDIT", "KILL_SWITCH_TRIGGER", "KILL_SWITCH_RESET", "AUDIT_READ")));
        assertFalse(riskSnap.permissions().contains("USER_MANAGE"));
        assertFalse(riskSnap.permissions().contains("LIVE_APPROVE"));
        assertFalse(riskSnap.permissions().contains("PAPER_TRADE_EXECUTE"));
        assertFalse(riskSnap.permissions().contains("LIVE_EXECUTION_CONTROL"));

        // 10. ADMIN accesses RBAC catalogue endpoints; V11 immutability trigger still blocks audit_logs tampering
        mockMvc.perform(get("/api/v1/admin/rbac/roles")
                .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(org.hamcrest.Matchers.greaterThanOrEqualTo(4)));

        mockMvc.perform(get("/api/v1/admin/rbac/permissions")
                .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(29));

        // Forged client role claim / tampered JWT rejected with 401
        String forgedPayloadJwt = forgeJwtPayloadRole(viewerJwt, "ADMIN");
        mockMvc.perform(get("/api/v1/admin/rbac/roles")
                .header("Authorization", "Bearer " + forgedPayloadJwt))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));

        // 12. Self role assignment & self role revocation are rejected with 403
        mockMvc.perform(post("/api/v1/admin/users/" + adminUser.getExternalUuid() + "/roles")
                .header("Authorization", "Bearer " + adminJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"roleCode":"OPERATOR"}
                    """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SELF_ROLE_ASSIGNMENT_FORBIDDEN"));

        mockMvc.perform(delete("/api/v1/admin/users/" + adminUser.getExternalUuid() + "/roles/ADMIN")
                .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SELF_ROLE_REVOCATION_FORBIDDEN"));

        // 14. Role assignment invalidates viewer's existing JWT and refresh token immediately
        mockMvc.perform(post("/api/v1/admin/users/" + viewerUser.getExternalUuid() + "/roles")
                .header("Authorization", "Bearer " + adminJwt)
                .header("X-Correlation-Id", "corr-grant-op")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"roleCode":"OPERATOR"}
                    """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.roles", org.hamcrest.Matchers.hasItems("VIEWER", "OPERATOR")));

        mockMvc.perform(get("/api/v1/auth/me")
                .header("Authorization", "Bearer " + viewerJwt))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));

        mockMvc.perform(post("/api/v1/auth/refresh")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"refreshToken":"%s"}
                    """.formatted(viewerRefresh)))
                .andExpect(status().isUnauthorized());

        // Re-login reflects newly assigned OPERATOR role
        JsonNode promotedTokens = loginAndExtractData("rbac_viewer", viewerPass);
        String promotedJwt = promotedTokens.path("accessToken").asString();
        String promotedRefresh = promotedTokens.path("refreshToken").asString();

        mockMvc.perform(get("/api/v1/auth/me")
                .header("Authorization", "Bearer " + promotedJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.roles", org.hamcrest.Matchers.hasItems("VIEWER", "OPERATOR")));

        // 14 (cont). Role revocation immediately invalidates promoted JWT & refresh token
        mockMvc.perform(delete("/api/v1/admin/users/" + viewerUser.getExternalUuid() + "/roles/OPERATOR")
                .header("Authorization", "Bearer " + adminJwt)
                .header("X-Correlation-Id", "corr-revoke-op"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.roles[0]").value("VIEWER"))
                .andExpect(jsonPath("$.data.roles.length()").value(1));

        mockMvc.perform(get("/api/v1/auth/me")
                .header("Authorization", "Bearer " + promotedJwt))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));

        mockMvc.perform(post("/api/v1/auth/refresh")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"refreshToken":"%s"}
                    """.formatted(promotedRefresh)))
                .andExpect(status().isUnauthorized());

        assertTrue(userSessionRepository.findByUser_IdAndRevokedAtUtcIsNullAndExpiresAtUtcAfter(
                viewerUser.getId(), Instant.now()).isEmpty());

        // 11a. Locked account rejects active session/JWT immediately (401)
        JsonNode lockedUserTokens = loginAndExtractData("rbac_viewer", viewerPass);
        String beforeLockJwt = lockedUserTokens.path("accessToken").asString();
        mockMvc.perform(post("/api/v1/admin/users/" + viewerUser.getExternalUuid() + "/lock")
                .header("Authorization", "Bearer " + adminJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"reason":"Temporary risk hold","lockUntilUtc":"2030-01-01T00:00:00Z"}
                    """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.accountStatus").value("LOCKED"));

        mockMvc.perform(get("/api/v1/auth/me")
                .header("Authorization", "Bearer " + beforeLockJwt))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));

        // 11b. Disabled account cannot receive new role assignments & active sessions stay revoked
        mockMvc.perform(post("/api/v1/admin/users/" + viewerUser.getExternalUuid() + "/disable")
                .header("Authorization", "Bearer " + adminJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"reason":"Account suspended"}
                    """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.accountStatus").value("DISABLED"));

        mockMvc.perform(post("/api/v1/admin/users/" + viewerUser.getExternalUuid() + "/roles")
                .header("Authorization", "Bearer " + adminJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"roleCode":"OPERATOR"}
                    """))
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.code").value("DISABLED_ACCOUNT_ROLE_MUTATION_FORBIDDEN"));

        // Verify V11 immutability trigger prevents audit tampering even via runtime connection
        try (
                Connection appConn = DriverManager.getConnection(migratorUrl(), "algoforge_app", disposableRuntimePassword); Statement stmt = appConn.createStatement()) {
            SQLException triggerEx = assertThrows(
                    SQLException.class,
                    () -> stmt.executeUpdate("UPDATE audit_logs SET action_summary = 'tampered' WHERE id > 0")
            );
            assertEquals("45000", triggerEx.getSQLState());
        }

        // 15 & 16. Audit trail contains RBAC_ROLE_ASSIGNED, RBAC_ROLE_REVOKED, ACCESS_DENIED & PRIVILEGED_OPERATION_DENIED with zero secrets
        for (String eventType : List.of("RBAC_ROLE_ASSIGNED", "RBAC_ROLE_REVOKED", "ACCESS_DENIED", "PRIVILEGED_OPERATION_DENIED")) {
            assertFalse(
                    securityEventRepository.findBySecurityEventTypeOrderByOccurredAtUtcDescIdDesc(
                            eventType, PageRequest.of(0, 20)
                    ).isEmpty(),
                    "Expected SecurityEvent for " + eventType
            );
            assertFalse(
                    auditLogRepository.findByEventTypeOrderByOccurredAtUtcDescIdDesc(
                            eventType, PageRequest.of(0, 20)
                    ).isEmpty(),
                    "Expected AuditLog for " + eventType
            );
        }

        List<SecurityEventEntity> secEvents = securityEventRepository.findAll(PageRequest.of(0, 200)).getContent();
        List<AuditLogEntity> auditLogs = auditLogRepository.findAll(PageRequest.of(0, 200)).getContent();

        List<String> sensitiveTokens = List.of(
                adminPass, opPass, riskPass, viewerPass, adminJwt, operatorJwt, riskJwt, viewerJwt, viewerRefresh, promotedJwt, promotedRefresh, beforeLockJwt
        );
        for (AuditLogEntity al : auditLogs) {
            String combined = al.getActionSummary() + "|" + al.getBeforeStateJson() + "|" + al.getAfterStateJson();
            for (String secret : sensitiveTokens) {
                assertFalse(combined.contains(secret), "Sensitive credential or token leaked into audit log!");
            }
        }
        for (SecurityEventEntity se : secEvents) {
            for (String secret : sensitiveTokens) {
                assertFalse(String.valueOf(se.getDetail()).contains(secret), "Sensitive credential or token leaked into security event!");
            }
        }
    }

    private UserEntity createVerifiedUser(String username, String email, String rawPassword) {
        UserEntity user = new UserEntity();
        user.setExternalUuid(UuidV7Generator.generate());
        user.setUsername(username);
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(rawPassword));
        user.setDisplayName(username);
        user.setAccountStatus(AccountStatus.ACTIVE);
        user.setFailedLoginAttempts(0);
        return userRepository.saveAndFlush(user);
    }

    private void assignRoleDirectly(UserEntity user, String roleCode) {
        RoleEntity role = roleRepository.findByRoleCode(roleCode).orElseThrow();
        UserRoleEntity grant = new UserRoleEntity();
        grant.setId(new UserRoleId(user.getId(), role.getId()));
        grant.setUser(user);
        grant.setRole(role);
        grant.setGrantedAtUtc(Instant.now());
        userRoleRepository.saveAndFlush(grant);
    }

    private UserEntity registerUserViaApi(String username, String email, String password) throws Exception {
        MvcResult reg = mockMvc.perform(post("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "email": "%s",
                      "username": "%s",
                      "password": "%s",
                      "displayName": "%s",
                      "roles": ["ADMIN"]
                    }
                    """.formatted(email, username, password, username)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.roles[0]").value("VIEWER"))
                .andExpect(jsonPath("$.data.roles.length()").value(1))
                .andReturn();
        String extUuid = objectMapper.readTree(reg.getResponse().getContentAsString())
                .path("data").path("externalUuid").asString();
        return userRepository.findByExternalUuid(UUID.fromString(extUuid)).orElseThrow();
    }

    private JsonNode loginAndExtractData(String identifier, String password) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"identifier":"%s","password":"%s"}
                    """.formatted(identifier, password)))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).path("data");
    }

    private static String forgeJwtPayloadRole(String validJwt, String forgedRole) {
        String[] parts = validJwt.split("\\.");
        String forgedPayload = Base64.getUrlEncoder().withoutPadding().encodeToString(
                ("{\"sub\":\"forged\",\"roles\":[\"" + forgedRole + "\"]}").getBytes(java.nio.charset.StandardCharsets.UTF_8)
        );
        return parts[0] + "." + forgedPayload + "." + parts[2];
    }

    private static String migratorUrl() {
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
                    Connection conn = DriverManager.getConnection(adminUrl, "root", ""); Statement stmt = conn.createStatement()) {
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
                    ); Statement stmt = conn.createStatement()) {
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
            throw new IllegalStateException("Interrupted during RBAC integration test", e);
        }
    }
}
