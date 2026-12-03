package com.algoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.common.validation.PositiveFinancialAmount;
import com.algoforge.common.validation.ValidEnum;
import com.algoforge.common.validation.ValidUuid;
import com.algoforge.enums.AccountStatus;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Verifies reusable Bean Validation conventions for API and service command objects. */
class BeanValidationConventionsTest {

    private static ValidatorFactory validatorFactory;
    private static Validator validator;

    record SampleCommand(
        @NotBlank @ValidUuid String externalUuid,
        @NotBlank @Size(min = 3, max = 64) String symbol,
        @NotNull @Min(1) Integer retries,
        @NotNull @PositiveFinancialAmount @Digits(integer = 16, fraction = 8) BigDecimal amount,
        @NotNull @DecimalMin("0.0000") @Digits(integer = 6, fraction = 4) BigDecimal marginRate,
        @NotBlank @ValidEnum(enumClass = AccountStatus.class) String accountStatus,
        @ValidEnum(enumClass = AccountStatus.class, ignoreCase = true) String optionalStatus
    ) {
    }

    @BeforeAll
    static void setupValidator() {
        validatorFactory = Validation.buildDefaultValidatorFactory();
        validator = validatorFactory.getValidator();
    }

    @AfterAll
    static void closeValidator() {
        if (validatorFactory != null) {
            validatorFactory.close();
        }
    }

    @Test
    void shouldAcceptValidUuidEnumPositiveFinancialAmountsAndBoundaries() {
        SampleCommand valid = new SampleCommand(
            UuidV7Generator.generate().toString(),
            "BTCUSD",
            1,
            new BigDecimal("0.00000001"),
            new BigDecimal("0.0500"),
            "ACTIVE",
            "pending_2fa"
        );

        Set<ConstraintViolation<SampleCommand>> violations = validator.validate(valid);
        assertTrue(violations.isEmpty(), () -> "Expected zero violations, found: " + violations);
    }

    @Test
    void shouldAllowNullableOptionalCustomConstrainedFieldsUnlessRequiredExplicitly() {
        SampleCommand validWithNullOptional = new SampleCommand(
            UuidV7Generator.generate().toString(),
            "ETHUSD",
            2,
            new BigDecimal("100.50000000"),
            BigDecimal.ZERO,
            "LOCKED",
            null
        );

        assertTrue(validator.validate(validWithNullOptional).isEmpty());
    }

    @Test
    void shouldRejectInvalidRequiredLengthBoundsPositiveAmountsUuidAndEnum() {
        SampleCommand invalid = new SampleCommand(
            "invalid-uuid-value",
            "AB",
            0,
            BigDecimal.ZERO,
            new BigDecimal("-0.0001"),
            "active",
            "UNKNOWN_STATUS"
        );

        Set<String> failingProperties = validator.validate(invalid).stream()
            .map(v -> v.getPropertyPath().toString())
            .collect(Collectors.toSet());

        assertEquals(
            Set.of(
                "externalUuid",
                "symbol",
                "retries",
                "amount",
                "marginRate",
                "accountStatus",
                "optionalStatus"
            ),
            failingProperties
        );
    }
}
