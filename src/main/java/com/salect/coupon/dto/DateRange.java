package com.salect.coupon.dto;

import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.time.LocalDate;

/** min부터 max까지의 날짜(yyyy-MM-dd). 두 날짜도 포함한다. */
@Target(ElementType.FIELD)
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = DateRange.Validator.class)
@interface DateRange {

    String min();

    String max();

    String message() default "{min}부터 {max}까지의 날짜여야 합니다";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<DateRange, LocalDate> {

        private LocalDate min;
        private LocalDate max;

        @Override
        public void initialize(DateRange constraint) {
            min = LocalDate.parse(constraint.min());
            max = LocalDate.parse(constraint.max());
        }

        @Override
        public boolean isValid(LocalDate value, ConstraintValidatorContext context) {
            return value == null || !(value.isBefore(min) || value.isAfter(max));
        }
    }
}
