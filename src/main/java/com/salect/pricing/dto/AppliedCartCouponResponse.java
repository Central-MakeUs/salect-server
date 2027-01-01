package com.salect.pricing.dto;

import com.salect.pricing.domain.CartCouponOffer;
import com.salect.pricing.domain.CouponSource;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/** 조합에 적용했거나 상품 상세에 안내할 주문 쿠폰의 조건. 할인액과 할인율 중 하나만 있다. */
public record AppliedCartCouponResponse(
        @Schema(description = "쿠폰의 출처. EVENT는 행사 쿠폰, OWNED는 보유 쿠폰이다.") CouponSource source,
        @Schema(nullable = true, description = "보유 쿠폰의 이름. 행사 쿠폰이면 null이다.") String name,
        @Schema(nullable = true, description = "최소 주문 금액(원). 조건이 없으면 null이다.") Integer minAmount,
        @Schema(nullable = true, description = "최소 상품 개수. 조건이 없으면 null이다.") Integer minCount,
        @Schema(nullable = true, description = "할인액(원). 할인율 쿠폰이면 null이다.") Integer discountAmount,
        @Schema(nullable = true, description = "할인율(%). 할인액 쿠폰이면 null이다.") Integer discountRate,
        @Schema(nullable = true, description = "최대 할인액(원). 제한이 없으면 null이다.")
                Integer maxDiscountAmount,
        @Schema(description = "이 시각까지 쓸 수 있다. 보유 쿠폰은 만료일의 한국 시각 23:59:59다.") Instant validUntil,
        @Schema(nullable = true, description = "행사 쿠폰의 정보를 마지막으로 확인한 시각. 보유 쿠폰이면 null이다.")
                Instant collectedAt) {

    /** 쿠폰을 쓰지 않아 coupon이 null이면 null을 준다. */
    public static AppliedCartCouponResponse from(CartCouponOffer coupon) {
        if (coupon == null) {
            return null;
        }
        return new AppliedCartCouponResponse(
                coupon.source(),
                coupon.name(),
                coupon.minAmount(),
                coupon.minCount(),
                coupon.discountAmount(),
                coupon.discountRate(),
                coupon.maxDiscountAmount(),
                coupon.validUntil(),
                coupon.collectedAt());
    }
}
