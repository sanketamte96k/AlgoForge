package com.algoforge.common.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Validates that a non-null {@link java.math.BigDecimal} financial amount is strictly greater than zero
 * without imposing arbitrary upper bounds.
 */
@Documented
@Constraint(validatedBy = PositiveFinancialAmountValidator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT, ElementType.TYPE_USE})
@Retention(RetentionPolicy.RUNTIME)
public @interface PositiveFinancialAmount {

    String message() default "must be strictly greater than zero";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
