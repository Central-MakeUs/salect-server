package com.salect.event.dto;

import com.salect.event.domain.CartCoupon;
import java.time.Instant;

/** 저장된 장바구니 쿠폰 조건 하나. */
public record AdminCartCouponResponse(
        String code,
        Integer minAmount,
        Integer minCount,
        Integer discountAmount,
        Integer discountRate,
        Integer maxDiscountAmount,
        boolean isStackable,
        Instant validFrom,
        Instant validUntil) {

    public static AdminCartCouponResponse from(CartCoupon coupon) {
        return new AdminCartCouponResponse(
                coupon.getCode(),
                coupon.getMinAmount(),
                coupon.getMinCount(),
                coupon.getDiscountAmount(),
                coupon.getDiscountRate(),
                coupon.getMaxDiscountAmount(),
                coupon.isStackable(),
                coupon.getValidFrom(),
                coupon.getValidUntil());
    }
}
