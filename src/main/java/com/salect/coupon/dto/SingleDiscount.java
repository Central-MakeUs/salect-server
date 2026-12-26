package com.salect.coupon.dto;

import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** 할인액과 할인율 중 하나만 있어야 하고, 최대 할인액은 할인율일 때만 있을 수 있다. 여러 값을 함께 보지만 오류는 필드의 것으로 알린다. */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = SingleDiscount.Validator.class)
@interface SingleDiscount {

    String message() default "할인액과 할인율 중 하나만 있어야 합니다";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<SingleDiscount, OwnedCouponRequest> {

        @Override
        public boolean isValid(OwnedCouponRequest request, ConstraintValidatorContext context) {
            boolean hasAmount = request.discountAmount() != null;
            boolean hasRate = request.discountRate() != null;
            if (hasAmount == hasRate) {
                return reject(
                        context, "discountAmount", context.getDefaultConstraintMessageTemplate());
            }
            if (hasAmount && request.maxDiscountAmount() != null) {
                return reject(context, "maxDiscountAmount", "최대 할인액은 할인율과 함께만 보낼 수 있습니다");
            }
            return true;
        }

        private static boolean reject(
                ConstraintValidatorContext context, String field, String message) {
            context.disableDefaultConstraintViolation();
            context.buildConstraintViolationWithTemplate(message)
                    .addPropertyNode(field)
                    .addConstraintViolation();
            return false;
        }
    }
}
