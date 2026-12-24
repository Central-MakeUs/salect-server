package com.salect.global.common.validation;

import com.fasterxml.jackson.annotation.JacksonAnnotationsInside;
import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import jakarta.validation.ReportAsSingleViolation;
import jakarta.validation.constraints.Pattern;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import tools.jackson.databind.annotation.JsonDeserialize;

/** Firebase 설치 ID. JSON 문자열만 받고, 영문·숫자·-·_ 1~200자다. 필수인지는 정하지 않는다(null 통과). */
@Target(ElementType.FIELD)
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = {})
@Pattern(regexp = "[A-Za-z0-9_-]{1,200}")
@ReportAsSingleViolation
@JacksonAnnotationsInside
@JsonDeserialize(using = StrictStringDeserializer.class)
public @interface Fid {

    String message() default "영문, 숫자, -, _로 된 1~200자여야 합니다";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
