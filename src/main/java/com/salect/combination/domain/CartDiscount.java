package com.salect.combination.domain;

import java.util.List;

/** 주문 전체에 가장 유리한 쿠폰 한 장을 골라 예상 결제 금액을 계산한다. 합계는 단가의 합이고, 할인액이 같으면 목록에서 앞에 있는 쿠폰을 쓴다. */
public class CartDiscount {

    private final List<CartCouponOffer> coupons;

    /** 할인액만 비교할 때 보는 쿠폰이고 최대 할인이 큰 순서다. 어떤 쿠폰인지까지 정할 때는 순서를 지키려고 전체를 본다. */
    private final List<CartCouponOffer> usefulCoupons;

    public CartDiscount(List<CartCouponOffer> coupons) {
        this.coupons = List.copyOf(coupons);
        this.usefulCoupons = UsefulCoupons.of(coupons);
    }

    /** savedAmount는 쿠폰 할인액만이다. */
    CartPrice price(long totalAmount, int itemCount) {
        long best = 0;
        CartCouponOffer bestCoupon = null;
        for (CartCouponOffer coupon : coupons) {
            if (coupon.isUsable(totalAmount, itemCount)) {
                long discount = coupon.discountOf(totalAmount);
                if (discount > best) {
                    best = discount;
                    bestCoupon = coupon;
                }
            }
        }
        return new CartPrice(totalAmount - best, best, bestCoupon);
    }

    /** {@link #price}의 할인액만 구한다. 조합을 수없이 비교할 때 객체를 만들지 않으려고 쓴다. */
    long discountAmount(long totalAmount, int itemCount) {
        long best = 0;
        for (CartCouponOffer coupon : usefulCoupons) {
            // 뒤의 쿠폰은 최대 할인이 더 작거나 같아 볼 필요가 없다
            if (coupon.maxDiscount() <= best) {
                break;
            }
            if (coupon.isUsable(totalAmount, itemCount)) {
                best = Math.max(best, coupon.discountOf(totalAmount));
            }
        }
        return best;
    }

    /**
     * 상품을 더 담아 결제 금액이 줄어드는 경우까지 포함해, 예산에 들 수 있는 가장 큰 합계. 이보다 크면 무엇을 더 담아도 예산을 넘는다.
     *
     * <p>조건을 모두 채웠다고 보면 어떤 쿠폰이든 합계가 클수록 결제 금액이 줄지 않으므로 이분 탐색으로 찾는다.
     */
    long maxAffordableTotal(long budget, long upperBound) {
        long low = 0;
        long high = upperBound;
        while (low < high) {
            long middle = low + (high - low + 1) / 2;
            if (middle - maxDiscount(middle) <= budget) {
                low = middle;
            } else {
                high = middle - 1;
            }
        }
        return low;
    }

    private long maxDiscount(long totalAmount) {
        long max = 0;
        for (CartCouponOffer coupon : usefulCoupons) {
            max = Math.max(max, coupon.discountOf(totalAmount));
        }
        return max;
    }
}
