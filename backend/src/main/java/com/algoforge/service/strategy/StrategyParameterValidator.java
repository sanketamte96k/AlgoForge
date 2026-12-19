package com.algoforge.service.strategy;

import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.enums.StrategyParamType;
import com.algoforge.service.strategy.dto.StrategyDtos.StrategyParameterInput;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Validates version-scoped strategy parameters (including exact {@link BigDecimal} precision
 * and numeric range bounds), canonicalizes DSL JSON specifications, and computes deterministic
 * {@code spec_sha256} hashes.
 */
@Component
public class StrategyParameterValidator {

    private static final int MAX_PARAM_VALUE_LENGTH = 255;
    private static final Pattern KEY_PATTERN = Pattern.compile("^[A-Za-z][A-Za-z0-9_.-]{0,63}$");
    private static final Set<String> APPROVED_DSL_INSTRUMENTS = Set.of(
        "BTC", "BTCUSD", "ETH", "ETHUSD", "PAXG", "PAXGUSD"
    );

    private final ObjectMapper objectMapper;

    public StrategyParameterValidator(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /** Validates and canonicalizes parameter inputs deterministically sorted by {@code paramKey}. */
    public List<ValidatedParameter> validateParameters(List<StrategyParameterInput> inputs) {
        if (inputs == null || inputs.isEmpty()) {
            return List.of();
        }
        Set<String> seenKeys = new HashSet<>();
        List<ValidatedParameter> validated = new ArrayList<>(inputs.size());
        for (StrategyParameterInput input : inputs) {
            if (input == null) {
                throw new BusinessRuleViolationException("INVALID_PARAMETER", "Parameter entry must not be null.");
            }
            String key = input.paramKey() == null ? "" : input.paramKey().trim();
            if (!KEY_PATTERN.matcher(key).matches()) {
                throw new BusinessRuleViolationException("INVALID_PARAMETER_KEY",
                    "Invalid parameter key '" + key + "'.");
            }
            if (!seenKeys.add(key)) {
                throw new BusinessRuleViolationException("DUPLICATE_PARAMETER_KEY",
                    "Duplicate parameter key '" + key + "' within strategy version.");
            }
            String label = input.paramLabel() == null ? "" : input.paramLabel().trim();
            if (label.isEmpty() || label.length() > 100) {
                throw new BusinessRuleViolationException("INVALID_PARAMETER_LABEL",
                    "Parameter '" + key + "' label must be between 1 and 100 characters.");
            }
            if (input.paramType() == null) {
                throw new BusinessRuleViolationException("UNSUPPORTED_PARAMETER_TYPE",
                    "Parameter '" + key + "' type must not be null.");
            }

            if (input.minValue() != null && input.maxValue() != null
                && input.minValue().compareTo(input.maxValue()) > 0) {
                throw new BusinessRuleViolationException("INVALID_PARAMETER_RANGE",
                    "Parameter '" + key + "' has minValue greater than maxValue.");
            }

            String normalizedValue = validateAndNormalizeValue(
                key,
                input.paramType(),
                input.paramValue(),
                input.minValue(),
                input.maxValue()
            );
            validated.add(new ValidatedParameter(key, label, input.paramType(), normalizedValue));
        }
        validated.sort(Comparator.comparing(ValidatedParameter::paramKey));
        return List.copyOf(validated);
    }

    /** Parses, canonicalizes, and returns compact valid JSON for {@code dsl_spec_json}. */
    public String canonicalizeDslSpec(String rawDslSpecJson) {
        if (rawDslSpecJson == null || rawDslSpecJson.isBlank()) {
            throw new BusinessRuleViolationException("INVALID_DSL_SPEC", "dslSpecJson must not be blank.");
        }
        JsonNode root;
        try {
            root = objectMapper.readTree(rawDslSpecJson);
        } catch (JacksonException ex) {
            throw new BusinessRuleViolationException("INVALID_DSL_SPEC", "dslSpecJson is not valid JSON.");
        }
        if (root == null || !root.isObject()) {
            throw new BusinessRuleViolationException("INVALID_DSL_SPEC", "dslSpecJson must be a JSON object.");
        }
        validateDslInstrumentScope(root);
        Object canonicalTree = toCanonicalStructure(root);
        return objectMapper.writeValueAsString(canonicalTree);
    }

    private static void validateDslInstrumentScope(JsonNode root) {
        for (String singleKey : List.of("instrument", "symbol", "baseAsset")) {
            JsonNode node = root.get(singleKey);
            if (node != null && !node.isNull()) {
                if (!node.isString()) {
                    throw new BusinessRuleViolationException(
                        "UNSUPPORTED_STRATEGY_INSTRUMENT",
                        "Strategy DSL field '" + singleKey + "' must specify BTCUSD, ETHUSD, or PAXGUSD."
                    );
                }
                requireApprovedDslSymbol(node.asString());
            }
        }
        JsonNode instrumentsNode = root.get("instruments");
        if (instrumentsNode != null && !instrumentsNode.isNull()) {
            if (!instrumentsNode.isArray() || instrumentsNode.isEmpty()) {
                throw new BusinessRuleViolationException(
                    "UNSUPPORTED_STRATEGY_INSTRUMENT",
                    "Strategy DSL field 'instruments' must be a non-empty array of approved symbols (BTCUSD, ETHUSD, PAXGUSD)."
                );
            }
            for (JsonNode item : instrumentsNode) {
                if (!item.isString()) {
                    throw new BusinessRuleViolationException(
                        "UNSUPPORTED_STRATEGY_INSTRUMENT",
                        "Each entry in 'instruments' must be a supported symbol (BTCUSD, ETHUSD, PAXGUSD)."
                    );
                }
                requireApprovedDslSymbol(item.asString());
            }
        }
    }

    private static void requireApprovedDslSymbol(String rawSymbol) {
        String normalized = rawSymbol == null ? "" : rawSymbol.trim().toUpperCase(Locale.ROOT);
        if (!APPROVED_DSL_INSTRUMENTS.contains(normalized)) {
            throw new BusinessRuleViolationException(
                "UNSUPPORTED_STRATEGY_INSTRUMENT",
                "Unsupported strategy instrument '" + normalized + "'. Only BTCUSD, ETHUSD, and PAXGUSD are permitted."
            );
        }
    }

    /** Computes deterministic lowercase SHA-256 hex digest over canonical DSL JSON + sorted parameters. */
    public String computeSpecSha256(String canonicalDslJson, List<ValidatedParameter> sortedParams) {
        Map<String, Object> hashEnvelope = new LinkedHashMap<>();
        hashEnvelope.put("dslSpec", toCanonicalStructure(objectMapper.readTree(canonicalDslJson)));

        List<Map<String, String>> paramNodes = new ArrayList<>(sortedParams.size());
        for (ValidatedParameter p : sortedParams) {
            Map<String, String> item = new LinkedHashMap<>();
            item.put("key", p.paramKey());
            item.put("type", p.paramType().name());
            item.put("value", p.paramValue());
            paramNodes.add(item);
        }
        hashEnvelope.put("parameters", paramNodes);

        byte[] canonicalBytes = objectMapper.writeValueAsString(hashEnvelope).getBytes(StandardCharsets.UTF_8);
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(canonicalBytes);
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 MessageDigest unavailable", ex);
        }
    }

    /** Recomputes canonical SHA-256 digest from persisted DSL JSON & sorted parameter entities, failing closed on corruption. */
    public String recomputeSpecSha256FromPersisted(
        String persistedDslJson,
        List<com.algoforge.entity.StrategyParameterEntity> params
    ) {
        if (persistedDslJson == null || persistedDslJson.isBlank()) {
            throw new BusinessRuleViolationException("INVALID_DSL_SPEC", "Persisted dslSpecJson is empty or missing.");
        }
        JsonNode root;
        try {
            root = objectMapper.readTree(persistedDslJson);
        } catch (JacksonException ex) {
            throw new BusinessRuleViolationException("INVALID_DSL_SPEC", "Persisted dslSpecJson is corrupt JSON.");
        }
        if (root == null || !root.isObject()) {
            throw new BusinessRuleViolationException("INVALID_DSL_SPEC", "Persisted dslSpecJson must be a JSON object.");
        }
        List<ValidatedParameter> sorted = new ArrayList<>();
        if (params != null) {
            for (var entity : params) {
                sorted.add(new ValidatedParameter(
                    entity.getParamKey(),
                    entity.getParamLabel(),
                    entity.getParamType(),
                    entity.getParamValue()
                ));
            }
            sorted.sort(Comparator.comparing(ValidatedParameter::paramKey));
        }
        return computeSpecSha256(objectMapper.writeValueAsString(toCanonicalStructure(root)), sorted);
    }

    public static boolean isApprovedDslSymbol(String rawSymbol) {
        if (rawSymbol == null) {
            return false;
        }
        return APPROVED_DSL_INSTRUMENTS.contains(rawSymbol.trim().toUpperCase(Locale.ROOT));
    }

    private String validateAndNormalizeValue(
        String key,
        StrategyParamType type,
        String rawValue,
        BigDecimal minValue,
        BigDecimal maxValue
    ) {
        if (rawValue == null || rawValue.isBlank()) {
            throw new BusinessRuleViolationException("INVALID_PARAMETER_VALUE",
                "Parameter '" + key + "' value must not be blank.");
        }
        String trimmed = rawValue.trim();
        String normalized = switch (type) {
            case INT -> validateInteger(key, trimmed, minValue, maxValue);
            case DECIMAL -> validateDecimal(key, trimmed, minValue, maxValue);
            case BOOLEAN -> validateBoolean(key, trimmed);
            case STRING -> {
                if (minValue != null || maxValue != null) {
                    throw new BusinessRuleViolationException("INVALID_PARAMETER_RANGE",
                        "Numeric bounds are only valid for INT or DECIMAL parameters.");
                }
                yield trimmed;
            }
            case JSON -> validateJson(key, trimmed, minValue, maxValue);
        };

        if (normalized.length() > MAX_PARAM_VALUE_LENGTH) {
            throw new BusinessRuleViolationException("PARAMETER_VALUE_TOO_LONG",
                "Parameter '" + key + "' exceeds maximum length of " + MAX_PARAM_VALUE_LENGTH + " characters.");
        }
        return normalized;
    }

    private static String validateInteger(String key, String trimmed, BigDecimal minValue, BigDecimal maxValue) {
        BigInteger parsed;
        try {
            parsed = new BigInteger(trimmed);
        } catch (NumberFormatException ex) {
            throw new BusinessRuleViolationException("INVALID_PARAMETER_VALUE",
                "Parameter '" + key + "' must be a valid integer value.");
        }
        checkNumericBounds(key, new BigDecimal(parsed), minValue, maxValue);
        return parsed.toString();
    }

    private static String validateDecimal(String key, String trimmed, BigDecimal minValue, BigDecimal maxValue) {
        BigDecimal parsed;
        try {
            parsed = new BigDecimal(trimmed);
        } catch (NumberFormatException ex) {
            throw new BusinessRuleViolationException("INVALID_PARAMETER_VALUE",
                "Parameter '" + key + "' must be a valid exact decimal value.");
        }
        checkNumericBounds(key, parsed, minValue, maxValue);
        // Preserves exact scale & precision without scientific notation or float/double conversion.
        return parsed.toPlainString();
    }

    private static String validateBoolean(String key, String trimmed) {
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (!"true".equals(lower) && !"false".equals(lower)) {
            throw new BusinessRuleViolationException("INVALID_PARAMETER_VALUE",
                "Parameter '" + key + "' must be 'true' or 'false'.");
        }
        return lower;
    }

    private String validateJson(String key, String trimmed, BigDecimal minValue, BigDecimal maxValue) {
        if (minValue != null || maxValue != null) {
            throw new BusinessRuleViolationException("INVALID_PARAMETER_RANGE",
                "Numeric bounds are only valid for INT or DECIMAL parameters.");
        }
        try {
            JsonNode node = objectMapper.readTree(trimmed);
            return objectMapper.writeValueAsString(toCanonicalStructure(node));
        } catch (JacksonException ex) {
            throw new BusinessRuleViolationException("INVALID_PARAMETER_VALUE",
                "Parameter '" + key + "' must be valid JSON.");
        }
    }

    private static void checkNumericBounds(String key, BigDecimal value, BigDecimal minValue, BigDecimal maxValue) {
        if (minValue != null && value.compareTo(minValue) < 0) {
            throw new BusinessRuleViolationException("PARAMETER_OUT_OF_RANGE",
                "Parameter '" + key + "' value " + value.toPlainString()
                    + " is below minimum " + minValue.toPlainString() + ".");
        }
        if (maxValue != null && value.compareTo(maxValue) > 0) {
            throw new BusinessRuleViolationException("PARAMETER_OUT_OF_RANGE",
                "Parameter '" + key + "' value " + value.toPlainString()
                    + " exceeds maximum " + maxValue.toPlainString() + ".");
        }
    }

    private static Object toCanonicalStructure(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (node.isObject()) {
            Map<String, Object> sorted = new TreeMap<>();
            node.properties().forEach(entry -> sorted.put(entry.getKey(), toCanonicalStructure(entry.getValue())));
            return sorted;
        }
        if (node.isArray()) {
            List<Object> items = new ArrayList<>(node.size());
            for (JsonNode item : node) {
                items.add(toCanonicalStructure(item));
            }
            return items;
        }
        if (node.isNumber()) {
            return node.decimalValue();
        }
        if (node.isBoolean()) {
            return node.booleanValue();
        }
        return node.asString();
    }

    public record ValidatedParameter(
        String paramKey,
        String paramLabel,
        StrategyParamType paramType,
        String paramValue
    ) {
    }
}
