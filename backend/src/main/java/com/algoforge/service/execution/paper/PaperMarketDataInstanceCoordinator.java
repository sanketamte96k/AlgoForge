package com.algoforge.service.execution.paper;

import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.config.MarketDataProperties;
import com.algoforge.repository.ServiceHealthEventRepository;
import com.algoforge.service.marketdata.cache.RedisRespTransport;
import com.zaxxer.hikari.HikariDataSource;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.util.HexFormat;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Option A Deployment Guard for LOW-4-DIST: Enforces explicit SINGLE-ACTIVE-INSTANCE execution
 * for PAPER entry authorization using an exclusive MySQL session advisory lock
 * ({@code GET_LOCK}) held on a dedicated database connection, plus fail-closed Redis liveness
 * verification when Redis coordination is enabled.
 *
 * <p>Rolling restarts and failover preserve fail-closed safety: only the single active leader holding
 * the advisory lock can authorize PAPER entries, while any promoted standby instance starts with an
 * empty runtime confirmation map and must receive fresh committed observations before enabling
 * entries.
 */
@Component
public class PaperMarketDataInstanceCoordinator {

    private static final Logger log = LoggerFactory.getLogger(PaperMarketDataInstanceCoordinator.class);

    private final DataSource dataSource;
    private final MarketDataProperties marketDataProperties;
    private final RedisRespTransport redisTransport;
    private final ServiceHealthEventRepository serviceHealthEventRepository;
    private final Clock utcClock;
    private final boolean singleInstanceEnforcementEnabled;
    private final boolean failFastStartup;
    private final String instanceId;
    private final Object leaseMonitor = new Object();
    private final AtomicLong authorizationEpoch = new AtomicLong(0L);
    private final AtomicBoolean redisPreviouslyUnavailable = new AtomicBoolean(false);

    private Connection leaseConnection;
    private String leaseLockName;
    private volatile boolean leaseHeld;
    private volatile boolean shuttingDown;
    private volatile Runnable onLeaseTakeoverResetCallback = () -> {};

    @Autowired
    public PaperMarketDataInstanceCoordinator(
        DataSource dataSource,
        MarketDataProperties marketDataProperties,
        RedisRespTransport redisTransport,
        ServiceHealthEventRepository serviceHealthEventRepository,
        Clock utcClock,
        @Value("${algoforge.paper.single-instance-enforcement.enabled:true}") boolean singleInstanceEnforcementEnabled,
        @Value("${algoforge.paper.single-instance-enforcement.fail-fast-startup:false}") boolean failFastStartup
    ) {
        this.dataSource = dataSource;
        this.marketDataProperties = marketDataProperties;
        this.redisTransport = redisTransport;
        this.serviceHealthEventRepository = serviceHealthEventRepository;
        this.utcClock = utcClock != null ? utcClock : Clock.systemUTC();
        this.singleInstanceEnforcementEnabled = singleInstanceEnforcementEnabled;
        this.failFastStartup = failFastStartup;
        this.instanceId = UUID.randomUUID().toString();
    }

    /** Factory for pure unit tests without a backing relational DataSource. */
    public static PaperMarketDataInstanceCoordinator standaloneForTests() {
        return new PaperMarketDataInstanceCoordinator(
            null,
            null,
            null,
            null,
            Clock.systemUTC(),
            false,
            false
        );
    }

    /** Factory for multi-instance integration testing sharing a real DataSource and optional Redis. */
    public static PaperMarketDataInstanceCoordinator createForTesting(
        DataSource dataSource,
        MarketDataProperties marketDataProperties,
        RedisRespTransport redisTransport,
        ServiceHealthEventRepository serviceHealthEventRepository,
        Clock clock,
        boolean singleInstanceEnforcementEnabled,
        boolean failFastStartup
    ) {
        PaperMarketDataInstanceCoordinator coord = new PaperMarketDataInstanceCoordinator(
            dataSource,
            marketDataProperties,
            redisTransport,
            serviceHealthEventRepository,
            clock,
            singleInstanceEnforcementEnabled,
            failFastStartup
        );
        coord.onStartupAcquireLease();
        return coord;
    }

    void registerLeaseTakeoverResetCallback(Runnable callback) {
        this.onLeaseTakeoverResetCallback = Objects.requireNonNull(callback);
    }

    @PostConstruct
    public void onStartupAcquireLease() {
        synchronized (leaseMonitor) {
            shuttingDown = false;
            if (!singleInstanceEnforcementEnabled || dataSource == null) {
                leaseHeld = true;
                return;
            }
        }
        boolean acquired = tryAcquireOrVerifyLeaseInternal();
        if (!acquired && failFastStartup) {
            throw new IllegalStateException(
                "Single-instance enforcement failure: another backend instance already holds the active "
                    + "paper market-data lock for this database (instanceId=" + instanceId + ")."
            );
        }
    }

    @PreDestroy
    public void releaseLease() {
        synchronized (leaseMonitor) {
            shuttingDown = true;
            leaseHeld = false;
            invokeTakeoverReset();
            if (leaseConnection != null) {
                try {
                    if (leaseLockName != null && !leaseConnection.isClosed() && leaseConnection.isValid(1)) {
                        try (PreparedStatement ps = leaseConnection.prepareStatement("SELECT RELEASE_LOCK(?)")) {
                            ps.setString(1, leaseLockName);
                            ps.executeQuery();
                        } catch (SQLException | RuntimeException ignored) {
                        }
                    }
                } catch (SQLException | RuntimeException ignored) {
                } finally {
                    try {
                        leaseConnection.close();
                    } catch (SQLException | RuntimeException ignored) {
                    }
                    leaseConnection = null;
                }
            }
        }
    }

    /**
     * Authoritatively verifies both single-instance exclusivity and Redis coordination reachability
     * (when enabled) before permitting any PAPER entry.
     */
    public void assertAuthorizedForPaperEntries() {
        if (shuttingDown) {
            throw new BusinessRuleViolationException(
                "MARKET_DATA_MULTI_INSTANCE_STANDBY",
                "Backend instance " + instanceId + " is shutting down; PAPER entries are disabled."
            );
        }
        if (isRedisEnabledAndUnavailable()) {
            throw new BusinessRuleViolationException(
                "MARKET_DATA_COORDINATION_UNAVAILABLE",
                "Redis coordination is enabled but unavailable; PAPER entries are blocked fail-closed."
            );
        }
        if (singleInstanceEnforcementEnabled && dataSource != null && !tryAcquireOrVerifyLeaseInternal()) {
            throw new BusinessRuleViolationException(
                "MARKET_DATA_MULTI_INSTANCE_STANDBY",
                "Another backend instance holds the single-instance paper market-data lock; standby instance "
                    + instanceId + " cannot authorize PAPER entries."
            );
        }
    }

    /**
     * Non-throwing coordination status for monitoring banners and health summaries.
     */
    public CoordinationStatus inspectCoordinationStatus() {
        if (shuttingDown) {
            return new CoordinationStatus(
                false,
                false,
                false,
                "INSTANCE SHUTTING DOWN (" + instanceId.substring(0, 8)
                    + "): Paper entry authority disabled pending shutdown."
            );
        }
        if (isRedisEnabledAndUnavailable()) {
            return new CoordinationStatus(
                false,
                false,
                true,
                "REDIS COORDINATION UNAVAILABLE: Paper entries blocked fail-closed until Redis recovers."
            );
        }
        if (!singleInstanceEnforcementEnabled || dataSource == null) {
            return new CoordinationStatus(true, false, false, null);
        }
        boolean active = tryAcquireOrVerifyLeaseInternal();
        if (!active) {
            return new CoordinationStatus(
                false,
                false,
                false,
                "SINGLE-INSTANCE STANDBY (" + instanceId.substring(0, 8)
                    + "): Another instance holds the active paper market-data lock; PAPER entries are blocked on this instance."
            );
        }
        return new CoordinationStatus(true, true, false, null);
    }

    public boolean isSingleInstanceEnforcementEnabled() {
        return singleInstanceEnforcementEnabled && dataSource != null;
    }

    public String getInstanceId() {
        return instanceId;
    }

    public long getAuthorizationEpoch() {
        return authorizationEpoch.get();
    }

    public boolean isAuthorizedAndUnchangedEpoch(long expectedEpoch) {
        if (authorizationEpoch.get() != expectedEpoch) {
            return false;
        }
        return inspectCoordinationStatus().authorizedForEntries()
            && authorizationEpoch.get() == expectedEpoch;
    }

    private void invokeTakeoverReset() {
        authorizationEpoch.incrementAndGet();
        onLeaseTakeoverResetCallback.run();
    }

    private boolean isRedisEnabledAndUnavailable() {
        if (marketDataProperties == null || marketDataProperties.getRedis() == null
            || !marketDataProperties.getRedis().isEnabled()) {
            return false;
        }
        boolean unavailable = false;
        if (redisTransport == null) {
            log.warn("Redis coordination enabled without transport bean (instanceId={}).", instanceId);
            unavailable = true;
        } else {
            try {
                boolean pong = redisTransport.ping();
                if (!pong) {
                    log.warn("Redis PING did not return PONG (instanceId={}).", instanceId);
                    unavailable = true;
                }
            } catch (IOException | RuntimeException ex) {
                log.warn("Redis coordination unavailable (instanceId={}): {}", instanceId, ex.getMessage());
                unavailable = true;
            }
        }
        if (unavailable) {
            redisPreviouslyUnavailable.set(true);
            invokeTakeoverReset();
            return true;
        }
        if (redisPreviouslyUnavailable.compareAndSet(true, false)) {
            // Conservative recovery: invalidate prior runtime confirmations on first healthy PONG
            // so fresh post-recovery market observations are required before entries reopen.
            invokeTakeoverReset();
            log.info(
                "Redis coordination recovered (instanceId={}); cleared runtime confirmations pending fresh observations.",
                instanceId
            );
        }
        return false;
    }

    private boolean tryAcquireOrVerifyLeaseInternal() {
        synchronized (leaseMonitor) {
            if (shuttingDown) {
                closeLeaseConnectionQuietly();
                leaseHeld = false;
                return false;
            }
            if (leaseHeld && leaseConnection != null) {
                try {
                    if (!leaseConnection.isClosed() && leaseConnection.isValid(1)
                        && isCurrentConnectionLockOwner(leaseConnection, leaseLockName)) {
                        return true;
                    }
                } catch (SQLException ignored) {
                }
                closeLeaseConnectionQuietly();
                leaseHeld = false;
                invokeTakeoverReset();
            }

            Connection candidate = null;
            try {
                candidate = openDedicatedLeaseConnection();
                String lockName = deriveSchemaAdvisoryLockName(candidate);
                boolean acquired = executeGetLock(candidate, lockName);
                if (acquired) {
                    leaseConnection = candidate;
                    leaseLockName = lockName;
                    leaseHeld = true;
                    // On acquisition or failover takeover, require fresh post-promotion observations.
                    invokeTakeoverReset();
                    return true;
                } else {
                    candidate.close();
                    leaseHeld = false;
                    log.warn("Standby instance fenced (instanceId={}): active lock held by peer instance.", instanceId);
                    return false;
                }
            } catch (SQLException ex) {
                if (candidate != null) {
                    try {
                        candidate.close();
                    } catch (SQLException ignored) {
                    }
                }
                leaseHeld = false;
                invokeTakeoverReset();
                log.warn("Failed verifying single-instance advisory lock (instanceId={}): {}", instanceId, ex.getMessage());
                return false;
            }
        }
    }

    /**
     * Opens an explicitly managed dedicated session for {@code GET_LOCK} outside Hikari's shared
     * pool when backed by {@link HikariDataSource}, preventing false {@code leak-detection-threshold}
     * warnings while preserving strict leak detection for application connections.
     */
    private Connection openDedicatedLeaseConnection() throws SQLException {
        if (dataSource instanceof HikariDataSource hikari
            && hikari.getJdbcUrl() != null
            && !hikari.getJdbcUrl().isBlank()) {
            Connection conn = hikari.getUsername() != null
                ? DriverManager.getConnection(hikari.getJdbcUrl(), hikari.getUsername(), hikari.getPassword())
                : DriverManager.getConnection(hikari.getJdbcUrl());
            conn.setAutoCommit(true);
            return conn;
        }
        return dataSource.getConnection();
    }

    private static boolean executeGetLock(Connection conn, String lockName) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("SELECT GET_LOCK(?, 0)")) {
            ps.setString(1, lockName);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    Number result = (Number) rs.getObject(1);
                    return result != null && result.intValue() == 1;
                }
                return false;
            }
        }
    }

    private static boolean isCurrentConnectionLockOwner(Connection conn, String lockName) throws SQLException {
        if (lockName == null) {
            return false;
        }
        try (PreparedStatement ps = conn.prepareStatement("SELECT IS_USED_LOCK(?) = CONNECTION_ID()")) {
            ps.setString(1, lockName);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    Number result = (Number) rs.getObject(1);
                    return result != null && result.intValue() == 1;
                }
                return false;
            }
        }
    }

    private static String deriveSchemaAdvisoryLockName(Connection conn) throws SQLException {
        String dbName = Optional.ofNullable(conn.getCatalog()).filter(s -> !s.isBlank()).orElse(null);
        if (dbName == null) {
            try (PreparedStatement ps = conn.prepareStatement("SELECT DATABASE()"); ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    dbName = rs.getString(1);
                }
            }
        }
        String raw = dbName == null ? "default" : dbName.trim();
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8));
            // MySQL 8.0 metadata lock names permit at most 64 characters.
            return "af:pmd:" + HexFormat.of().formatHex(hash).substring(0, 32);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    private void closeLeaseConnectionQuietly() {
        if (leaseConnection != null) {
            try {
                leaseConnection.close();
            } catch (SQLException ignored) {
            }
            leaseConnection = null;
        }
    }

    public record CoordinationStatus(
        boolean authorizedForEntries,
        boolean singleInstanceActiveLeader,
        boolean redisCoordinationBlocked,
        String restrictionBanner
    ) {
    }
}
