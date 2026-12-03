package com.algoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.enums.StrategyParamType;
import com.algoforge.enums.StrategyTimeframe;
import com.algoforge.service.research.ResearchFeatureConfigValidator;
import com.algoforge.service.research.dto.ResearchDtos.FeatureDefinitionInput;
import com.algoforge.service.research.dto.ResearchDtos.FeatureParamInput;
import com.algoforge.service.research.dto.ResearchDtos.ResearchFeatureConfigInput;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

/** Pure unit verification of research feature/indicator validation, BigDecimal precision, and canonical SHA-256. */
class ResearchFeatureConfigValidatorUnitTest {

    private final ResearchFeatureConfigValidator validator = new ResearchFeatureConfigValidator(new ObjectMapper());

    @Test
    void shouldPreserveExactBigDecimalScaleValidateTimeframesAndCanonicalizeHash() {
        assertEquals(StrategyTimeframe.M15, validator.parseTimeframe("15m"));
        assertEquals(StrategyTimeframe.H4, validator.parseTimeframe("H4"));

        ResearchFeatureConfigInput cfg1 = new ResearchFeatureConfigInput(
            "v1.0",
            List.of(
                new FeatureDefinitionInput(
                    "z_volatility",
                    "atr",
                    "15m",
                    List.of(
                        new FeatureParamInput("multiplier", StrategyParamType.DECIMAL, "2.5000", new BigDecimal("0.5"), new BigDecimal("5.0")),
                        new FeatureParamInput("length", StrategyParamType.INT, "14", new BigDecimal("2"), new BigDecimal("100"))
                    )
                ),
                new FeatureDefinitionInput(
                    "a_ema_spread",
                    "ema",
                    "1h",
                    List.of(
                        new FeatureParamInput("threshold", StrategyParamType.DECIMAL, "0.000012345678901234", null, null)
                    )
                )
            )
        );

        String json1 = validator.canonicalizeFeatureConfig(cfg1);
        assertEquals(true, json1.contains("0.000012345678901234"));
        assertEquals(true, json1.contains("2.5000"));
        assertEquals(true, json1.indexOf("a_ema_spread") < json1.indexOf("z_volatility"));

        ResearchFeatureConfigInput reordered = new ResearchFeatureConfigInput(
            "v1.0",
            List.of(cfg1.features().get(1), cfg1.features().get(0))
        );
        String json2 = validator.canonicalizeFeatureConfig(reordered);
        assertEquals(validator.sha256Hex(json1), validator.sha256Hex(json2));

        String modified = validator.canonicalizeFeatureConfig(new ResearchFeatureConfigInput(
            "v1.0",
            List.of(
                new FeatureDefinitionInput(
                    "a_ema_spread",
                    "ema",
                    "1h",
                    List.of(new FeatureParamInput("threshold", StrategyParamType.DECIMAL, "0.000012345678901235", null, null))
                )
            )
        ));
        assertNotEquals(validator.sha256Hex(json1), validator.sha256Hex(modified));
    }

    @Test
    void shouldRejectInvalidTimeframeDuplicateKeysOutOfRangeAndEmptyResultEvidence() {
        assertThrows(BusinessRuleViolationException.class, () -> validator.parseTimeframe("2h"));

        assertThrows(BusinessRuleViolationException.class, () ->
            validator.canonicalizeFeatureConfig(new ResearchFeatureConfigInput(
                "1.0",
                List.of(
                    new FeatureDefinitionInput("dup", "EMA", "15m", List.of()),
                    new FeatureDefinitionInput("dup", "RSI", "15m", List.of())
                )
            ))
        );

        assertThrows(BusinessRuleViolationException.class, () ->
            validator.canonicalizeIndicatorParams(List.of(
                new FeatureParamInput("alpha", StrategyParamType.DECIMAL, "0.95", new BigDecimal("0.01"), new BigDecimal("0.50"))
            ))
        );

        assertThrows(BusinessRuleViolationException.class, () ->
            validator.canonicalizeIndicatorParams(List.of(
                new FeatureParamInput("period", StrategyParamType.INT, "14.5", null, null)
            ))
        );

        assertThrows(BusinessRuleViolationException.class, () ->
            validator.canonicalizeNonEmptyJsonObject("{}", "MISSING", "Empty JSON rejected")
        );
        assertThrows(BusinessRuleViolationException.class, () ->
            validator.canonicalizeNonEmptyJsonObject("[1,2]", "MISSING", "Array JSON rejected")
        );
    }
}
