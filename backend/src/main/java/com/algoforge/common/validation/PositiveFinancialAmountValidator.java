package com.algoforge.common.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import java.math.BigDecimal;

/** Bean validator checking strictly positive {@link BigDecimal} values (`signum() > 0`). */
public class PositiveFinancialAmountValidator
    implements ConstraintValidator<PositiveFinancialAmount, BigDecimal> {

    @Override
    public boolean isValid(BigDecimal value, ConstraintValidatorContext context) {
        if (value == null) {
            return true;
        }
        return value.signum() > 0;
    }
}
