package com.salect.combination.domain;

import com.salect.pricing.domain.CartCouponOffer;
import com.salect.pricing.domain.CouponSource;
import java.time.Instant;
import java.util.Random;

/** 테스트에 쓰는 쿠폰과 등급 할인율. */
final class Coupons {

    private static final Instant VALID_UNTIL = Instant.parse("2026-12-31T14:59:59Z");
    private static final Instant COLLECTED_AT = Instant.parse("2026-12-25T03:00:00Z");

    /** 0.01% 단위. 지금 쓰는 0~4%와 설정할 수 있는 더 큰 값. */
    private static final int[] GRADE_DISCOUNT_BASIS_POINTS = {
        0, 50, 100, 150, 200, 250, 300, 400, 1_000, 3_333, 5_000, 9_000, 10_000
    };

    private Coupons() {}

    static int randomGradeDiscountBasisPoints(Random random) {
        return GRADE_DISCOUNT_BASIS_POINTS[random.nextInt(GRADE_DISCOUNT_BASIS_POINTS.length)];
    }

    /** 쓴 쿠폰의 금액 조건을 등급 할인 전 합계로는 채우고 단가 합계로는 못 채우는지. 쿠폰을 쓰지 않아 null이면 false다. */
    static boolean isUsableOnlyBeforeGradeDiscount(CartCouponOffer used, long unitPriceTotal) {
        return used != null && used.minAmount() != null && unitPriceTotal < used.minAmount();
    }

    /** 조건과 할인은 그대로 두고 출처와 끝나는 시각만 바꾼다. */
    static CartCouponOffer withEnd(
            CartCouponOffer coupon, CouponSource source, Instant validUntil) {
        return new CartCouponOffer(
                source,
                coupon.name(),
                coupon.minAmount(),
                coupon.minCount(),
                coupon.discountAmount(),
                coupon.discountRate(),
                coupon.maxDiscountAmount(),
                validUntil,
                coupon.collectedAt());
    }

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
