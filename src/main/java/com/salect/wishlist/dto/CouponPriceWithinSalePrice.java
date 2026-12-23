package com.salect.wishlist.dto;

import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** 쿠폰가는 판매가보다 클 수 없다. 두 값을 함께 보지만 오류는 couponPrice 필드의 것으로 알린다. */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = CouponPriceWithinSalePrice.Validator.class)
@interface CouponPriceWithinSalePrice {

    String message() default "쿠폰가는 판매가보다 클 수 없습니다";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator
            implements ConstraintValidator<CouponPriceWithinSalePrice, WishlistAddItemRequest> {

        @Override
        public boolean isValid(WishlistAddItemRequest item, ConstraintValidatorContext context) {
            if (item.salePrice() == null
                    || item.couponPrice() == null
                    || item.couponPrice() <= item.salePrice()) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            context.buildConstraintViolationWithTemplate(
                            context.getDefaultConstraintMessageTemplate())
                    .addPropertyNode("couponPrice")
                    .addConstraintViolation();
            return false;
        }
    }
}
