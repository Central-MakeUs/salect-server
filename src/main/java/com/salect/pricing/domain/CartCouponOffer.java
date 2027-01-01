package com.salect.pricing.domain;

import com.salect.coupon.domain.OwnedCoupon;
import com.salect.event.domain.CartCoupon;
import com.salect.global.util.KoreanDate;
import java.time.Instant;

/**
 * 주문 전체에 쓰는 쿠폰 한 장의 조건과 할인. 없는 조건은 null이고, 할인액과 할인율 중 하나만 있다. name은 보유 쿠폰에만, collectedAt은 행사 쿠폰에만
 * 있다.
 */
public record CartCouponOffer(
        CouponSource source,
        String name,
        Integer minAmount,
        Integer minCount,
        Integer discountAmount,
        Integer discountRate,
        Integer maxDiscountAmount,
        Instant validUntil,
        Instant collectedAt) {

    public static CartCouponOffer from(CartCoupon coupon) {
        return new CartCouponOffer(
                CouponSource.EVENT,
                null,
                coupon.getMinAmount(),
                coupon.getMinCount(),
                coupon.getDiscountAmount(),
                coupon.getDiscountRate(),
                coupon.getMaxDiscountAmount(),
                coupon.getValidUntil(),
                coupon.getCollectedAt());
    }

    public static CartCouponOffer from(OwnedCoupon coupon) {
        return new CartCouponOffer(
                CouponSource.OWNED,
                coupon.getName(),
                coupon.getMinAmount(),
                coupon.getMinCount(),
                coupon.getDiscountAmount(),
                coupon.getDiscountRate(),
                coupon.getMaxDiscountAmount(),
                KoreanDate.endOf(coupon.getValidUntil()),
                null);
    }

    /** 금액 조건은 등급 할인 전 합계로 본다. */
    public boolean isUsable(long totalBeforeGradeDiscount, int itemCount) {
        return (minAmount == null || totalBeforeGradeDiscount >= minAmount)
                && (minCount == null || itemCount >= minCount);
    }

    /** 단가 합계가 아무리 커도 이보다 많이 깎지 않는 금액. */
    public long maxDiscount() {
        if (discountAmount != null) {
            return discountAmount;
        }
        return maxDiscountAmount == null ? Long.MAX_VALUE : maxDiscountAmount;
    }

    /** 조건은 보지 않고 할인액만 계산한다. 1원 미만은 버리고, 최대 할인액과 단가 합계를 넘지 않는다. */
    public long discountOf(long unitPriceTotal) {
        if (discountAmount != null) {
            return Math.min(discountAmount, unitPriceTotal);
        }
        long discount = unitPriceTotal * discountRate / 100;
        return maxDiscountAmount == null ? discount : Math.min(discount, maxDiscountAmount);
    }
}
