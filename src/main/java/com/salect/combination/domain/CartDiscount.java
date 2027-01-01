package com.salect.combination.domain;

import com.salect.pricing.domain.CartCouponOffer;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * 주문 전체에 가장 유리한 쿠폰 한 장을 골라 예상 결제 금액을 계산한다. 쓸 수 있는지는 등급 할인 전 합계로, 할인액은 단가 합계로 정한다. 할인액이 같으면 목록에서 앞에
 * 있는 쿠폰을 쓴다.
 */
public class CartDiscount {

    private final List<CartCouponOffer> coupons;

    /** 할인액만 비교할 때 보는 쿠폰이고 최대 할인이 큰 순서다. 어떤 쿠폰인지까지 정할 때는 순서를 지키려고 전체를 본다. */
    private final List<CartCouponOffer> usefulCoupons;

    public CartDiscount(List<CartCouponOffer> coupons) {
        this.coupons = List.copyOf(coupons);
        this.usefulCoupons = UsefulCoupons.of(coupons);
    }

    /** 이 시각보다 늦게 끝나는 쿠폰만 순서대로 남긴다. 같은 시각에 끝나는 쿠폰은 뺀다. */
    CartDiscount endingAfter(Instant time) {
        return new CartDiscount(
                coupons.stream().filter(coupon -> coupon.validUntil().isAfter(time)).toList());
    }

    /** savedAmount는 쿠폰 할인액만이다. */
    CartPrice price(CartTotals cart) {
        long best = 0;
        CartCouponOffer bestCoupon = null;
        for (CartCouponOffer coupon : coupons) {
            if (coupon.isUsable(cart.totalBeforeGradeDiscount(), cart.itemCount())) {
                long discount = coupon.discountOf(cart.unitPriceTotal());
                if (discount > best) {
                    best = discount;
                    bestCoupon = coupon;
                }
            }
        }
        return new CartPrice(cart.unitPriceTotal() - best, best, bestCoupon);
    }

    /** {@link #price}의 할인액만 구한다. 조합을 수없이 비교할 때 결과 객체를 만들지 않고, 볼 쿠폰도 줄이려고 쓴다. */
    long discountAmount(CartTotals cart) {
        long best = 0;
        for (CartCouponOffer coupon : usefulCoupons) {
            // 뒤의 쿠폰은 최대 할인이 더 작거나 같아 볼 필요가 없다
            if (coupon.maxDiscount() <= best) {
                break;
            }
            if (coupon.isUsable(cart.totalBeforeGradeDiscount(), cart.itemCount())) {
                best = Math.max(best, coupon.discountOf(cart.unitPriceTotal()));
            }
        }
        return best;
    }

    /** 상품을 더 담아 결제 금액이 줄어드는 경우까지 포함해, 예산에 들 수 있는 가장 큰 단가 합계. 이보다 크면 무엇을 더 담아도 예산을 넘는다. */
    long maxAffordableTotal(long budget, long upperBound) {
        long max = Math.min(budget, upperBound);
        for (CartCouponOffer coupon : usefulCoupons) {
            max = Math.max(max, maxAffordableTotal(coupon, budget, upperBound));
        }
        return max;
    }

    /** 상품을 itemCount개 담을 때 예산에 드는 범위를, 쿠폰을 쓰지 않을 때와 쓸 수 있는 쿠폰마다 하나씩 준다. 어느 한 범위에 들면 예산에 든다. */
    List<AffordableRange> affordableRanges(long budget, int itemCount, long upperBound) {
        List<AffordableRange> ranges = new ArrayList<>();
        ranges.add(new AffordableRange(0, Math.min(budget, upperBound)));
        for (CartCouponOffer coupon : usefulCoupons) {
            if (coupon.minCount() == null || itemCount >= coupon.minCount()) {
                ranges.add(
                        new AffordableRange(
                                coupon.minAmount() == null ? 0 : coupon.minAmount(),
                                maxAffordableTotal(coupon, budget, upperBound)));
            }
        }
        return ranges;
    }

    /** 조건을 채웠다고 보면 단가 합계가 클수록 결제 금액이 줄지 않으므로 이분 탐색으로 찾는다. */
    private static long maxAffordableTotal(CartCouponOffer coupon, long budget, long upperBound) {
        long low = 0;
        long high = upperBound;
        while (low < high) {
            long middle = low + (high - low + 1) / 2;
            if (middle - coupon.discountOf(middle) <= budget) {
                low = middle;
            } else {
                high = middle - 1;
            }
        }
        return low;
    }
}
