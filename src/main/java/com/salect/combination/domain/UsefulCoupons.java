package com.salect.combination.domain;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** 어떤 장바구니에서도 다른 쿠폰보다 유리할 수 없는 쿠폰을 뺀다. 조합을 수없이 비교할 때 볼 쿠폰을 줄이려고 쓴다. */
final class UsefulCoupons {

    private UsefulCoupons() {}

    /** 최대 할인이 큰 순서로 준다. */
    static List<CartCouponOffer> of(List<CartCouponOffer> coupons) {
        List<CartCouponOffer> useful = new ArrayList<>();
        for (CartCouponOffer coupon : coupons) {
            if (useful.stream().noneMatch(other -> covers(other, coupon))) {
                useful.removeIf(other -> covers(coupon, other));
                useful.add(coupon);
            }
        }
        useful.sort(Comparator.comparingLong(CartCouponOffer::maxDiscount).reversed());
        return List.copyOf(useful);
    }

    /** other를 쓸 수 있으면 coupon도 항상 쓸 수 있고, 그때 깎는 금액이 적지 않은지. */
    private static boolean covers(CartCouponOffer coupon, CartCouponOffer other) {
        return zeroIfNull(coupon.minAmount()) <= zeroIfNull(other.minAmount())
                && zeroIfNull(coupon.minCount()) <= zeroIfNull(other.minCount())
                && discountsAtLeast(coupon, other);
    }

    private static boolean discountsAtLeast(CartCouponOffer coupon, CartCouponOffer other) {
        if (coupon.discountAmount() != null) {
            return coupon.discountAmount() >= other.maxDiscount();
        }
        boolean isRateAtLeast =
                other.discountRate() != null
                        && coupon.discountRate() >= other.discountRate()
                        && coupon.maxDiscount() >= other.maxDiscount();
        // 합계가 클수록 많이 깎으므로, other를 쓸 수 있는 가장 작은 합계에서 이미 other의 최대만큼 깎으면 그 위에서도 그렇다
        return isRateAtLeast
                || coupon.discountOf(zeroIfNull(other.minAmount())) >= other.maxDiscount();
    }

    private static int zeroIfNull(Integer minimum) {
        return minimum == null ? 0 : minimum;
    }
}
