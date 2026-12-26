package com.salect.coupon.dto;

import com.salect.coupon.domain.OwnedCoupon;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;

/** 보유 쿠폰 하나. discountAmount와 discountRate 중 하나만 값이 있다. */
public record OwnedCouponResponse(
        Long id,
        String name,
        @Schema(nullable = true, description = "할인액(원)") Integer discountAmount,
        @Schema(nullable = true, description = "할인율(%)") Integer discountRate,
        @Schema(nullable = true, description = "최소 주문 금액(원). 조건이 없으면 null이다.") Integer minAmount,
        @Schema(nullable = true, description = "최소 상품 개수. 조건이 없으면 null이다.") Integer minCount,
        @Schema(nullable = true, description = "최대 할인액(원). 정하지 않았으면 null이다.")
                Integer maxDiscountAmount,
        @Schema(description = "이날(한국 날짜)까지 쓸 수 있다.") LocalDate validUntil) {

    public static OwnedCouponResponse from(OwnedCoupon coupon) {
        return new OwnedCouponResponse(
                coupon.getId(),
                coupon.getName(),
                coupon.getDiscountAmount(),
                coupon.getDiscountRate(),
                coupon.getMinAmount(),
                coupon.getMinCount(),
                coupon.getMaxDiscountAmount(),
                coupon.getValidUntil());
    }
}
