package com.salect.pricing.domain;

import com.salect.coupon.domain.OwnedCoupon;
import com.salect.event.domain.CartCoupon;
import java.util.List;
import java.util.stream.Stream;

/** 회원이 지금 쓸 수 있는 주문 쿠폰. 할인액이 같으면 앞의 쿠폰을 쓴다. */
public record CartCouponOffers(List<CartCouponOffer> coupons) {

    /** 할인액이 같으면 행사 쿠폰을 쓰도록 먼저 둔다. */
    public static CartCouponOffers of(
            List<CartCoupon> cartCoupons, List<OwnedCoupon> ownedCoupons) {
        return new CartCouponOffers(
                Stream.concat(
                                cartCoupons.stream().map(CartCouponOffer::from),
                                ownedCoupons.stream().map(CartCouponOffer::from))
                        .toList());
    }

    /**
     * 이 상품을 사면서 쓰려고 할 때 가장 많이 깎는 쿠폰. 최소 금액이 예상가보다 크면 그 금액을 채웠다고 보고 비교하고, 최소 개수는 보지 않는다. 깎을 쿠폰이 없으면
     * null이다.
     */
    public CartCouponOffer findBestFor(int expectedPrice) {
        long best = 0;
        CartCouponOffer bestCoupon = null;
        for (CartCouponOffer coupon : coupons) {
            int minAmount = coupon.minAmount() == null ? 0 : coupon.minAmount();
            long discount = coupon.discountOf(Math.max(expectedPrice, minAmount));
            if (discount > best) {
                best = discount;
                bestCoupon = coupon;
            }
        }
        return bestCoupon;
    }
}
