package com.algoforge.common.mapping;

import com.algoforge.common.exception.BusinessRuleViolationException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import org.hibernate.Hibernate;

/**
 * Explicit DTO/entity mapping helpers enforcing BigDecimal precision/scale preservation,
 * UUIDv7 external identifier handling, UTC timestamps, enum fidelity, and lazy-loading boundaries
 * without reflection-based mapping frameworks.
 */
public final class MappingSupport {

    private MappingSupport() {
    }

    /**
     * Guards against accidentally triggering or serializing uninitialized Hibernate lazy proxies
     * outside active transactional boundaries (`open-in-view=false`).
     */
    public static <T> T requireInitialized(T association, String associationName) {
        Objects.requireNonNull(association, associationName + " must not be null");
        if (!Hibernate.isInitialized(association)) {
            throw new IllegalStateException(
                "Lazy association '" + associationName + "' must be initialized before DTO mapping"
            );
        }
        return association;
    }

    /**
     * Maps a nullable association only when present and already initialized; returns null if absent,
     * or throws if an uninitialized lazy proxy crosses the mapping boundary.
     */
    public static <S, D> D mapIfInitialized(S source, String associationName, Function<S, D> mapper) {
        Objects.requireNonNull(mapper, "mapper must not be null");
        if (source == null) {
            return null;
        }
        return mapper.apply(requireInitialized(source, associationName));
    }

    /**
     * Scales a {@link BigDecimal} strictly using explicit scale and {@link RoundingMode#HALF_UP}
     * without passing through IEEE floating-point types.
     */
    public static BigDecimal normalizeScale(BigDecimal value, int scale) {
        return value == null ? null : value.setScale(scale, RoundingMode.HALF_UP);
    }

    /**
     * Verifies a {@link BigDecimal} value does not exceed the target MySQL DECIMAL scale and
     * normalizes trailing zeros to match column scale cleanly.
     */
    public static BigDecimal requireScaleAtMost(BigDecimal value, int maxScale, String fieldName) {
        if (value == null) {
            return null;
        }
        if (value.scale() > maxScale && value.stripTrailingZeros().scale() > maxScale) {
            throw new BusinessRuleViolationException(
                "INVALID_DECIMAL_SCALE",
                fieldName + " exceeds supported scale of " + maxScale
            );
        }
        return value.setScale(maxScale, RoundingMode.UNNECESSARY);
    }

    public static String toUuidString(UUID uuid) {
        return uuid == null ? null : uuid.toString();
    }

    public static UUID parseUuid(String rawUuid, String fieldName) {
        if (rawUuid == null || rawUuid.isBlank()) {
            throw new BusinessRuleViolationException("INVALID_UUID", fieldName + " must not be blank");
        }
        try {
            return UUID.fromString(rawUuid);
        } catch (IllegalArgumentException ex) {
            throw new BusinessRuleViolationException("INVALID_UUID", fieldName + " must be a valid UUID");
        }
    }

    public static Instant preserveUtc(Instant timestamp) {
        return timestamp;
    }

    public static String toEnumName(Enum<?> value) {
        return value == null ? null : value.name();
    }
}
