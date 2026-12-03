package com.algoforge.service.research;

import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.enums.StrategyParamType;
import com.algoforge.enums.StrategyTimeframe;
import com.algoforge.service.research.dto.ResearchDtos.FeatureDefinitionInput;
import com.algoforge.service.research.dto.ResearchDtos.FeatureParamInput;
import com.algoforge.service.research.dto.ResearchDtos.ResearchFeatureConfigInput;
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
 * Validates and canonicalizes research feature/indicator configurations and strategy timeframe
 * inputs, preserving exact {@link BigDecimal} scale and precision and producing reproducible
 * SHA-256 digests without implementing quantitative indicator formulas.
 */
@Component
public class ResearchFeatureConfigValidator {

    private static final int MAX_PARAM_VALUE_LENGTH = 255;
    private static final Pattern KEY_PATTERN = Pattern.compile("^[A-Za-z][A-Za-z0-9_.-]{0,63}$");
    private static final Pattern CODE_PATTERN = Pattern.compile("^[A-Za-z0-9_.-]{1,32}$");

    private final ObjectMapper objectMapper;

    public ResearchFeatureConfigValidator(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /** Parses supported {@link StrategyTimeframe} from canonical DB code or enum name. */
    public StrategyTimeframe parseTimeframe(String rawTimeframe) {
        if (rawTimeframe == null || rawTimeframe.isBlank()) {
            throw new BusinessRuleViolationException("INVALID_TIMEFRAME", "timeframe must not be blank.");
        }
        String trimmed = rawTimeframe.trim();
        for (StrategyTimeframe tf : StrategyTimeframe.values()) {
            if (tf.getCode().equalsIgnoreCase(trimmed) || tf.name().equalsIgnoreCase(trimmed)) {
                return tf;
            }
        }
        throw new BusinessRuleViolationException(
            "INVALID_TIMEFRAME",
            "Unsupported timeframe '" + trimmed + "'. Supported values: 1m, 5m, 15m, 30m, 1h, 4h, 1d."
        );
    }

    /** Validates and serializes a canonical, sorted research feature configuration JSON string. */
    public String canonicalizeFeatureConfig(ResearchFeatureConfigInput input) {
        if (input == null || input.features() == null || input.features().isEmpty()) {
            throw new BusinessRuleViolationException(
                "INVALID_FEATURE_CONFIG",
                "featureConfig must include at least one feature definition."
            );
        }

        String configVersion = (input.configVersion() == null || input.configVersion().isBlank())
            ? "1.0"
            : input.configVersion().trim();

        Set<String> seenFeatureKeys = new HashSet<>();
        List<Map<String, Object>> normalizedFeatures = new ArrayList<>(input.features().size());
        for (FeatureDefinitionInput feature : input.features()) {
            if (feature == null) {
                throw new BusinessRuleViolationException("INVALID_FEATURE_CONFIG", "Feature item must not be null.");
            }
            String featureKey = feature.featureKey() == null ? "" : feature.featureKey().trim();
            if (!KEY_PATTERN.matcher(featureKey).matches()) {
                throw new BusinessRuleViolationException("INVALID_FEATURE_KEY",
                    "Invalid featureKey '" + featureKey + "'.");
            }
            if (!seenFeatureKeys.add(featureKey)) {
                throw new BusinessRuleViolationException("DUPLICATE_FEATURE_KEY",
                    "Duplicate featureKey '" + featureKey + "' in feature configuration.");
            }
            String indicatorCode = feature.indicatorCode() == null ? "" : feature.indicatorCode().trim().toUpperCase(Locale.ROOT);
            if (!CODE_PATTERN.matcher(indicatorCode).matches()) {
                throw new BusinessRuleViolationException("INVALID_INDICATOR_CODE",
                    "Invalid indicatorCode '" + indicatorCode + "'.");
            }
            StrategyTimeframe tf = parseTimeframe(feature.timeframe());
            List<Map<String, Object>> normalizedParams = normalizeParamList(feature.parameters());

            Map<String, Object> featureNode = new LinkedHashMap<>();
            featureNode.put("featureKey", featureKey);
            featureNode.put("indicatorCode", indicatorCode);
            featureNode.put("timeframe", tf.getCode());
            featureNode.put("parameters", normalizedParams);
            normalizedFeatures.add(featureNode);
        }

        normalizedFeatures.sort(Comparator.comparing(m -> (String) m.get("featureKey")));
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("configVersion", configVersion);
        envelope.put("features", normalizedFeatures);
        return objectMapper.writeValueAsString(envelope);
    }

    /** Validates indicator parameter definitions and returns deterministic canonical JSON. */
    public String canonicalizeIndicatorParams(List<FeatureParamInput> params) {
        if (params == null || params.isEmpty()) {
            throw new BusinessRuleViolationException(
                "INVALID_INDICATOR_PARAMS",
                "Indicator configuration requires at least one parameter."
            );
        }
        List<Map<String, Object>> normalized = normalizeParamList(params);
        return objectMapper.writeValueAsString(Map.of("parameters", normalized));
    }

    /** Validates and canonicalizes an arbitrary non-empty JSON object (e.g. execution result evidence). */
    public String canonicalizeNonEmptyJsonObject(String rawJson, String errorCode, String errorMessage) {
        if (rawJson == null || rawJson.isBlank()) {
            throw new BusinessRuleViolationException(errorCode, errorMessage);
        }
        JsonNode root;
        try {
            root = objectMapper.readTree(rawJson);
        } catch (JacksonException ex) {
            throw new BusinessRuleViolationException(errorCode, errorMessage);
        }
        if (root == null || !root.isObject() || root.isEmpty()) {
            throw new BusinessRuleViolationException(errorCode, errorMessage);
        }
        return objectMapper.writeValueAsString(toCanonicalStructure(root));
    }

    /** Computes deterministic SHA-256 hex digest for canonical JSON text. */
    public String sha256Hex(String canonicalJson) {
        if (canonicalJson == null || canonicalJson.isBlank()) {
            return null;
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                .digest(canonicalJson.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 MessageDigest unavailable", ex);
        }
    }

    private List<Map<String, Object>> normalizeParamList(List<FeatureParamInput> inputs) {
        if (inputs == null || inputs.isEmpty()) {
            return List.of();
        }
        Set<String> seenKeys = new HashSet<>();
        List<Map<String, Object>> normalized = new ArrayList<>(inputs.size());
        for (FeatureParamInput p : inputs) {
            if (p == null) {
                throw new BusinessRuleViolationException("INVALID_PARAMETER", "Parameter item must not be null.");
            }
            String key = p.key() == null ? "" : p.key().trim();
            if (!KEY_PATTERN.matcher(key).matches()) {
                throw new BusinessRuleViolationException("INVALID_PARAMETER_KEY",
                    "Invalid parameter key '" + key + "'.");
            }
            if (!seenKeys.add(key)) {
                throw new BusinessRuleViolationException("DUPLICATE_PARAMETER_KEY",
                    "Duplicate parameter key '" + key + "'.");
            }
            if (p.type() == null) {
                throw new BusinessRuleViolationException("UNSUPPORTED_PARAMETER_TYPE",
                    "Parameter '" + key + "' type must not be null.");
            }
            if (p.minValue() != null && p.maxValue() != null
                && p.minValue().compareTo(p.maxValue()) > 0) {
                throw new BusinessRuleViolationException("INVALID_PARAMETER_RANGE",
                    "Parameter '" + key + "' has minValue greater than maxValue.");
            }
            String canonicalValue = validateAndNormalizeValue(key, p.type(), p.value(), p.minValue(), p.maxValue());

            Map<String, Object> item = new LinkedHashMap<>();
            item.put("key", key);
            item.put("type", p.type().name());
            item.put("value", canonicalValue);
            normalized.add(item);
        }
        normalized.sort(Comparator.comparing(m -> (String) m.get("key")));
        return List.copyOf(normalized);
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
                        "Numeric bounds apply only to INT or DECIMAL parameters.");
                }
                yield trimmed;
            }
            case JSON -> validateJson(key, trimmed, minValue, maxValue);
        };
        if (normalized.length() > MAX_PARAM_VALUE_LENGTH) {
            throw new BusinessRuleViolationException("PARAMETER_VALUE_TOO_LONG",
                "Parameter '" + key + "' exceeds max length of " + MAX_PARAM_VALUE_LENGTH + ".");
        }
        return normalized;
    }

    private static String validateInteger(String key, String trimmed, BigDecimal minValue, BigDecimal maxValue) {
        BigInteger parsed;
        try {
            parsed = new BigInteger(trimmed);
        } catch (NumberFormatException ex) {
            throw new BusinessRuleViolationException("INVALID_PARAMETER_VALUE",
                "Parameter '" + key + "' must be a valid integer.");
        }
        checkBounds(key, new BigDecimal(parsed), minValue, maxValue);
        return parsed.toString();
    }

    private static String validateDecimal(String key, String trimmed, BigDecimal minValue, BigDecimal maxValue) {
        BigDecimal parsed;
        try {
            parsed = new BigDecimal(trimmed);
        } catch (NumberFormatException ex) {
            throw new BusinessRuleViolationException("INVALID_PARAMETER_VALUE",
                "Parameter '" + key + "' must be an exact BigDecimal value.");
        }
        checkBounds(key, parsed, minValue, maxValue);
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
                "Numeric bounds apply only to INT or DECIMAL parameters.");
        }
        try {
            JsonNode node = objectMapper.readTree(trimmed);
            return objectMapper.writeValueAsString(toCanonicalStructure(node));
        } catch (JacksonException ex) {
            throw new BusinessRuleViolationException("INVALID_PARAMETER_VALUE",
                "Parameter '" + key + "' must be valid JSON.");
        }
    }

    private static void checkBounds(String key, BigDecimal val, BigDecimal minValue, BigDecimal maxValue) {
        if (minValue != null && val.compareTo(minValue) < 0) {
            throw new BusinessRuleViolationException("PARAMETER_OUT_OF_RANGE",
                "Parameter '" + key + "' value " + val.toPlainString()
                    + " is below minimum " + minValue.toPlainString() + ".");
        }
        if (maxValue != null && val.compareTo(maxValue) > 0) {
            throw new BusinessRuleViolationException("PARAMETER_OUT_OF_RANGE",
                "Parameter '" + key + "' value " + val.toPlainString()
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
}
