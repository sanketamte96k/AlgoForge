package com.algoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.enums.StrategyParamType;
import com.algoforge.service.strategy.StrategyParameterValidator;
import com.algoforge.service.strategy.StrategyParameterValidator.ValidatedParameter;
import com.algoforge.service.strategy.dto.StrategyDtos.StrategyParameterInput;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

/** Pure unit verification of deterministic JSON canonicalization, BigDecimal exactness, and parameter validation. */
class StrategyParameterValidatorUnitTest {

    private final StrategyParameterValidator validator = new StrategyParameterValidator(new ObjectMapper());

    @Test
    void shouldPreserveExactBigDecimalPrecisionAndDeterministicOrdering() {
        List<StrategyParameterInput> inputs = List.of(
            new StrategyParameterInput(
                "riskFraction",
                "Risk Fraction",
                StrategyParamType.DECIMAL,
                "0.000012345678901234",
                new BigDecimal("0.000001000000000000"),
                new BigDecimal("0.050000000000000000")
            ),
            new StrategyParameterInput(
                "fastEma",
                "Fast EMA",
                StrategyParamType.INT,
                "12",
                new BigDecimal("2"),
                new BigDecimal("50")
            ),
            new StrategyParameterInput(
                "trailingEnabled",
                "Trailing Stop Enabled",
                StrategyParamType.BOOLEAN,
                "TRUE",
                null,
                null
            ),
            new StrategyParameterInput(
                "filters",
                "JSON Filters",
                StrategyParamType.JSON,
                "{\"z\":2,\"a\":1}",
                null,
                null
            )
        );

        List<ValidatedParameter> validated = validator.validateParameters(inputs);
        assertEquals(4, validated.size());
        assertEquals("fastEma", validated.get(0).paramKey());
        assertEquals("filters", validated.get(1).paramKey());
        assertEquals("{\"a\":1,\"z\":2}", validated.get(1).paramValue());
        assertEquals("riskFraction", validated.get(2).paramKey());
        assertEquals("0.000012345678901234", validated.get(2).paramValue());
        assertEquals("trailingEnabled", validated.get(3).paramKey());
        assertEquals("true", validated.get(3).paramValue());

        String shaA = validator.computeSpecSha256("{\"b\":2,\"a\":1}", validated);
        String shaB = validator.computeSpecSha256("{\"a\":1,\"b\":2}", validated);
        assertEquals(64, shaA.length());
        assertEquals(shaA, shaB);

        List<ValidatedParameter> changed = validator.validateParameters(List.of(
            new StrategyParameterInput("riskFraction", "Risk Fraction", StrategyParamType.DECIMAL, "0.000012345678901235", null, null)
        ));
        assertNotEquals(shaA, validator.computeSpecSha256("{\"a\":1,\"b\":2}", changed));
    }

    @Test
    void shouldRejectInvalidTypesRangesDuplicateKeysAndMalformedDsl() {
        assertThrows(BusinessRuleViolationException.class, () ->
            validator.validateParameters(List.of(
                new StrategyParameterInput("ema", "EMA", StrategyParamType.INT, "12.5", null, null)
            ))
        );
        assertThrows(BusinessRuleViolationException.class, () ->
            validator.validateParameters(List.of(
                new StrategyParameterInput("risk", "Risk", StrategyParamType.DECIMAL, "0.25", null, new BigDecimal("0.10"))
            ))
        );
        assertThrows(BusinessRuleViolationException.class, () ->
            validator.validateParameters(List.of(
                new StrategyParameterInput("enabled", "Enabled", StrategyParamType.BOOLEAN, "yes", null, null)
            ))
        );
        assertThrows(BusinessRuleViolationException.class, () ->
            validator.validateParameters(List.of(
                new StrategyParameterInput("dup", "First", StrategyParamType.STRING, "a", null, null),
                new StrategyParameterInput("dup", "Second", StrategyParamType.STRING, "b", null, null)
            ))
        );
        assertThrows(BusinessRuleViolationException.class, () -> validator.canonicalizeDslSpec("[1,2,3]"));
        assertThrows(BusinessRuleViolationException.class, () -> validator.canonicalizeDslSpec("{broken"));
    }
}
