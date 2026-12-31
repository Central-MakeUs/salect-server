package com.salect.purchase.dto;

import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** 답과 다시 보지 않기 중 하나만 있어야 한다. 두 값을 함께 보지만 오류는 answer 필드의 것으로 알린다. */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = SingleUpdate.Validator.class)
@interface SingleUpdate {

    String message() default "answer와 isPromptHidden 중 하나만 있어야 합니다";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<SingleUpdate, PurchaseUpdateRequest> {

        @Override
        public boolean isValid(PurchaseUpdateRequest request, ConstraintValidatorContext context) {
            if ((request.answer() == null) != (request.isPromptHidden() == null)) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            context.buildConstraintViolationWithTemplate(
                            context.getDefaultConstraintMessageTemplate())
                    .addPropertyNode("answer")
                    .addConstraintViolation();
            return false;
        }
    }
}
