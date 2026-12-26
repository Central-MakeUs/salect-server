package com.salect.combination.domain;

import java.time.Instant;

/** 테스트에 쓰는 쿠폰. */
final class Coupons {

    private static final Instant VALID_UNTIL = Instant.parse("2026-12-31T14:59:59Z");
    private static final Instant COLLECTED_AT = Instant.parse("2026-12-25T03:00:00Z");

    private Coupons() {}

    static CartCouponOffer amountCoupon(Integer minAmount, Integer minCount, int discountAmount) {
        return new CartCouponOffer(
                CouponSource.EVENT,
                null,
                minAmount,
                minCount,
                discountAmount,
                null,
                null,
                VALID_UNTIL,
                COLLECTED_AT);
    }

    static CartCouponOffer rateCoupon(
            Integer minAmount, Integer minCount, int discountRate, Integer maxDiscountAmount) {
        return new CartCouponOffer(
                CouponSource.EVENT,
                null,
                minAmount,
                minCount,
                null,
                discountRate,
                maxDiscountAmount,
                VALID_UNTIL,
                COLLECTED_AT);
    }
}
