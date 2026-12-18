package com.algoforge;

import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.entity.InstrumentEntity;
import com.algoforge.entity.PortfolioEntity;
import com.algoforge.repository.InstrumentRepository;
import com.algoforge.repository.PortfolioRepository;
import com.algoforge.repository.UserRepository;
import com.algoforge.service.execution.paper.PaperMarketDataHealthService;
import com.algoforge.service.execution.paper.PaperMarketDataInstanceCoordinator;
import com.algoforge.service.execution.paper.PaperMarketDataInstanceCoordinator.CoordinationStatus;
import com.algoforge.service.execution.paper.dto.PaperOperationsDtos.InstrumentFeedHealthItem;
import com.algoforge.service.execution.paper.dto.PaperOperationsDtos.MarketDataHealthSummaryResponse;
import com.algoforge.service.execution.paper.dto.PaperOperationsDtos.RecordMarketObservationRequest;
import com.algoforge.service.identity.AuthenticatedUserPrincipal;
import com.algoforge.service.identity.RbacConstants;
import com.zaxxer.hikari.HikariDataSource;
import com.zaxxer.hikari.HikariPoolMXBean;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Headless worker JVM entry point launched as an independent OS process by
 * {@link Phase16_4_3_16MultiProcessAdvisoryLockIntegrationTest} to exercise genuine separate-JVM
 * MySQL session advisory locking ({@code GET_LOCK}), {@code KILL CONNECTION} failover recovery,
 * Hikari connection retention, and Redis coordination fail-closed semantics.
 */
public final class PaperAdvisoryLockWorkerProcess {

    private PaperAdvisoryLockWorkerProcess() {
    }

    public static void main(String[] args) throws Exception {
        java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("UTC"));
        Map<String, String> params = parseArgs(args);
        String jdbcUrl = params.get("jdbcUrl");
        String dbUser = params.get("dbUser");
        String dbPass = params.get("dbPass");
        String jwtSecret = params.get("jwtSecret");
        String portfolioUuidStr = params.get("portfolioUuid");
        String username = params.get("username");
        boolean redisEnabled = Boolean.parseBoolean(params.getOrDefault("redisEnabled", "false"));
        String redisHost = params.getOrDefault("redisHost", "127.0.0.1");
        String redisPort = params.getOrDefault("redisPort", "6379");

        String[] springArgs = new String[] {
            "--server.port=0",
            "--server.address=127.0.0.1",
            "--spring.main.banner-mode=off",
            "--spring.config.import=",
            "--spring.datasource.url=" + jdbcUrl,
            "--spring.datasource.username=" + dbUser,
            "--spring.datasource.password=" + dbPass,
            "--spring.datasource.hikari.maximum-pool-size=4",
            "--spring.datasource.hikari.minimum-idle=1",
            "--spring.datasource.hikari.leak-detection-threshold=1500",
            "--spring.jpa.hibernate.ddl-auto=validate",
            "--spring.flyway.enabled=false",
            "--algoforge.security.bcrypt-strength=10",
            "--algoforge.security.jwt.signing-secret=" + jwtSecret,
            "--algoforge.security.jwt.access-token-ttl-seconds=300",
            "--algoforge.exchange.delta-india.enabled=false",
            "--algoforge.market-data.delta-india.enabled=false",
            "--algoforge.market-data.delta-india.ws-enabled=false",
            "--algoforge.quant-engine.enabled=false",
            "--algoforge.notification.dispatcher.enabled=false",
            "--algoforge.paper.single-instance-enforcement.enabled=true",
            "--algoforge.paper.single-instance-enforcement.fail-fast-startup=false",
            "--algoforge.market-data.redis.enabled=" + redisEnabled,
            "--algoforge.market-data.redis.host=" + redisHost,
            "--algoforge.market-data.redis.port=" + redisPort,
            "--algoforge.market-data.redis.connect-timeout=500ms",
            "--algoforge.market-data.redis.read-timeout=500ms"
        };

        try (ConfigurableApplicationContext ctx = new SpringApplicationBuilder(AlgoForgeApplication.class)
            .web(WebApplicationType.SERVLET)
            .run(springArgs)) {

            PaperMarketDataInstanceCoordinator coordinator = ctx.getBean(PaperMarketDataInstanceCoordinator.class);
            PaperMarketDataHealthService healthService = ctx.getBean(PaperMarketDataHealthService.class);
            InstrumentRepository instrumentRepo = ctx.getBean(InstrumentRepository.class);
            PortfolioRepository portfolioRepo = ctx.getBean(PortfolioRepository.class);
            UserRepository userRepo = ctx.getBean(UserRepository.class);
            DataSource dataSource = ctx.getBean(DataSource.class);

            PortfolioEntity portfolio = portfolioRepo.findByExternalUuid(UUID.fromString(portfolioUuidStr)).orElseThrow();
            var actor = userRepo.findByUsername(username).orElseThrow();

            long pid = ProcessHandle.current().pid();
            CoordinationStatus initStatus = coordinator.inspectCoordinationStatus();
            System.out.println("READY|" + pid + "|" + coordinator.getInstanceId() + "|"
                + initStatus.authorizedForEntries() + "|" + initStatus.singleInstanceActiveLeader());
            System.out.flush();

            BufferedReader in = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
            String line;
            while ((line = in.readLine()) != null) {
                String trimmed = line.trim();
                if (trimmed.isEmpty()) {
                    continue;
                }
                String[] parts = trimmed.split("\\|");
                String cmd = parts[0];
                try {
                    authenticateOperator(actor.getId(), actor.getExternalUuid(), actor.getUsername());
                    switch (cmd) {
                        case "STATUS" -> {
                            CoordinationStatus st = coordinator.inspectCoordinationStatus();
                            MarketDataHealthSummaryResponse summary = healthService.getHealthSummary();
                            boolean btcPermitted = summary.instruments().stream()
                                .filter(i -> "BTC".equals(i.instrumentSymbol()))
                                .findFirst()
                                .map(InstrumentFeedHealthItem::entryPermitted)
                                .orElse(false);
                            HikariPoolMXBean pool = ((HikariDataSource) dataSource).getHikariPoolMXBean();
                            int totalConn = pool != null ? pool.getTotalConnections() : -1;
                            int activeConn = pool != null ? pool.getActiveConnections() : -1;
                            int idleConn = pool != null ? pool.getIdleConnections() : -1;
                            String banner = st.restrictionBanner() == null
                                ? "NONE"
                                : st.restrictionBanner().replace("|", "/").replace("\n", " ");
                            System.out.println("STATUS|" + pid + "|" + st.authorizedForEntries() + "|"
                                + st.singleInstanceActiveLeader() + "|" + st.redisCoordinationBlocked() + "|"
                                + btcPermitted + "|" + totalConn + "|" + activeConn + "|" + idleConn + "|" + banner);
                        }
                        case "LOCK_CONN_ID" -> {
                            Object connObj = ReflectionTestUtils.getField(coordinator, "leaseConnection");
                            Object lockNameObj = ReflectionTestUtils.getField(coordinator, "leaseLockName");
                            String lockName = lockNameObj != null ? lockNameObj.toString() : "NONE";
                            String connId = "NONE";
                            if (connObj instanceof Connection conn && !conn.isClosed()) {
                                try (PreparedStatement ps = conn.prepareStatement("SELECT CONNECTION_ID()");
                                     ResultSet rs = ps.executeQuery()) {
                                    if (rs.next()) {
                                        connId = String.valueOf(rs.getLong(1));
                                    }
                                }
                            }
                            System.out.println("LOCK_CONN_ID|" + pid + "|" + connId + "|" + lockName);
                        }
                        case "RECORD_OBS" -> {
                            String exSym = parts[1];
                            BigDecimal bid = new BigDecimal(parts[2]);
                            BigDecimal ask = new BigDecimal(parts[3]);
                            BigDecimal mark = new BigDecimal(parts[4]);
                            Instant ts = Instant.parse(parts[5]);
                            authenticateOperator(actor.getId(), actor.getExternalUuid(), actor.getUsername());
                            try {
                                InstrumentFeedHealthItem res = healthService.recordObservation(
                                    new RecordMarketObservationRequest(exSym, bid, ask, mark, ts, null, false, null),
                                    portfolio, actor.getId(), "mp-obs-" + pid
                                );
                                System.out.println("RECORD_OBS|OK|" + res.entryPermitted() + "|" + res.healthStatus());
                            } catch (BusinessRuleViolationException ex) {
                                System.out.println("RECORD_OBS|ERR|" + ex.getErrorCode() + "|" + ex.getMessage().replace("|", "/"));
                            } finally {
                                SecurityContextHolder.clearContext();
                            }
                        }
                        case "ASSERT_ENTRY" -> {
                            String sym = parts[1];
                            InstrumentEntity inst = instrumentRepo.findBySymbol(sym).orElseThrow();
                            try {
                                healthService.assertHealthyForEntry(inst);
                                System.out.println("ASSERT_ENTRY|OK|NONE");
                            } catch (BusinessRuleViolationException ex) {
                                System.out.println("ASSERT_ENTRY|ERR|" + ex.getErrorCode());
                            }
                        }
                        case "QUIT" -> {
                            coordinator.releaseLease();
                            System.out.println("QUIT|OK|" + pid);
                            System.out.flush();
                            return;
                        }
                        default -> System.out.println("ERR|UNKNOWN_COMMAND|" + cmd);
                    }
                } catch (Throwable t) {
                    System.out.println("ERR|EXCEPTION|" + t.getClass().getSimpleName() + ":" + String.valueOf(t.getMessage()).replace("|", "/"));
                } finally {
                    SecurityContextHolder.clearContext();
                }
                System.out.flush();
            }
        }
    }

    private static void authenticateOperator(Long userId, UUID extUuid, String username) {
        var auths = List.of(
            new SimpleGrantedAuthority(RbacConstants.PERM_PAPER_TRADE_EXECUTE),
            new SimpleGrantedAuthority(RbacConstants.PERM_PAPER_READ),
            new SimpleGrantedAuthority(RbacConstants.PERM_MARKET_DATA_READ)
        );
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(
                new AuthenticatedUserPrincipal(userId, extUuid, username, null, auths),
                "N/A",
                auths
            )
        );
    }

    private static Map<String, String> parseArgs(String[] args) {
        Map<String, String> map = new HashMap<>();
        for (String arg : args) {
            if (arg.startsWith("--") && arg.contains("=")) {
                int idx = arg.indexOf('=');
                map.put(arg.substring(2, idx), arg.substring(idx + 1));
            }
        }
        return map;
    }
}
