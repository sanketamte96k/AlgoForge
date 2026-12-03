package com.algoforge.common.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** Bean validator checking string inputs against constants of {@link ValidEnum#enumClass()}. */
public class EnumConstraintValidator implements ConstraintValidator<ValidEnum, CharSequence> {

    private Set<String> allowedValues;
    private boolean ignoreCase;

    @Override
    public void initialize(ValidEnum constraintAnnotation) {
        this.ignoreCase = constraintAnnotation.ignoreCase();
        Enum<?>[] constants = constraintAnnotation.enumClass().getEnumConstants();
        Set<String> values = new HashSet<>(constants.length);
        for (Enum<?> constant : constants) {
            values.add(ignoreCase ? constant.name().toUpperCase(Locale.ROOT) : constant.name());
        }
        this.allowedValues = Set.copyOf(values);
    }

    @Override
    public boolean isValid(CharSequence value, ConstraintValidatorContext context) {
        if (value == null) {
            return true;
        }
        String candidate = value.toString();
        if (ignoreCase) {
            candidate = candidate.toUpperCase(Locale.ROOT);
        }
        return allowedValues.contains(candidate);
    }
}
