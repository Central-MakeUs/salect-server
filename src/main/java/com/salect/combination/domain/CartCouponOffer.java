package com.salect.combination.domain;

import java.time.Instant;

/** 장바구니 쿠폰 한 장의 조건과 할인. 없는 조건은 null이고, 할인액과 할인율 중 하나만 있다. */
public record CartCouponOffer(
        Integer minAmount,
        Integer minCount,
        Integer discountAmount,
        Integer discountRate,
        Integer maxDiscountAmount,
        Instant validUntil,
        Instant collectedAt) {

    boolean isUsable(long totalAmount, int itemCount) {
        return (minAmount == null || totalAmount >= minAmount)
                && (minCount == null || itemCount >= minCount);
    }

    /** 조건은 보지 않고 할인액만 계산한다. 1원 미만은 버리고, 최대 할인액과 합계를 넘지 않는다. */
    long discountOf(long totalAmount) {
        if (discountAmount != null) {
            return Math.min(discountAmount, totalAmount);
        }
        long discount = totalAmount * discountRate / 100;
        return maxDiscountAmount == null ? discount : Math.min(discount, maxDiscountAmount);
    }
}
