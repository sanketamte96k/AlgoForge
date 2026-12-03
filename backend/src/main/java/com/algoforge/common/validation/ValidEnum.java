package com.algoforge.common.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Validates that a non-null string matches a constant of the declared enum class. */
@Documented
@Constraint(validatedBy = EnumConstraintValidator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT, ElementType.TYPE_USE})
@Retention(RetentionPolicy.RUNTIME)
public @interface ValidEnum {

    Class<? extends Enum<?>> enumClass();

    boolean ignoreCase() default false;

    String message() default "must match an allowed enum value";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
