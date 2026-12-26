package com.salect.combination.dto;

import com.salect.combination.domain.CartCouponOffer;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/** 조합에 적용한 장바구니 쿠폰의 조건. 할인액과 할인율 중 하나만 있다. */
public record AppliedCartCouponResponse(
        @Schema(nullable = true, description = "최소 주문 금액(원). 조건이 없으면 null이다.") Integer minAmount,
        @Schema(nullable = true, description = "최소 상품 개수. 조건이 없으면 null이다.") Integer minCount,
        @Schema(nullable = true, description = "할인액(원). 할인율 쿠폰이면 null이다.") Integer discountAmount,
        @Schema(nullable = true, description = "할인율(%). 할인액 쿠폰이면 null이다.") Integer discountRate,
        @Schema(nullable = true, description = "최대 할인액(원). 제한이 없으면 null이다.")
                Integer maxDiscountAmount,
        @Schema(description = "이 시각까지 쓸 수 있다.") Instant validUntil,
        @Schema(description = "쿠폰 정보를 마지막으로 확인한 시각.") Instant collectedAt) {

    /** 쿠폰을 쓰지 않아 coupon이 null이면 null을 준다. */
    public static AppliedCartCouponResponse from(CartCouponOffer coupon) {
        if (coupon == null) {
            return null;
        }
        return new AppliedCartCouponResponse(
                coupon.minAmount(),
                coupon.minCount(),
                coupon.discountAmount(),
                coupon.discountRate(),
                coupon.maxDiscountAmount(),
                coupon.validUntil(),
                coupon.collectedAt());
    }
}
