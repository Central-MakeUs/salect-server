package com.salect.global.common.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import jakarta.validation.ReportAsSingleViolation;
import jakarta.validation.constraints.Pattern;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** PostgreSQL에 저장할 수 없는 글자(NUL, 짝 없는 서로게이트)가 없는 문자열. */
@Target(ElementType.FIELD)
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = {})
@Pattern(regexp = "[^\\x00\\p{Cs}]*")
@ReportAsSingleViolation
public @interface StorableText {

    String message() default "사용할 수 없는 문자가 있습니다";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
