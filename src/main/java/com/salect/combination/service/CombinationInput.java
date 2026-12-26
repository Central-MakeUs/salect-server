package com.salect.combination.service;

import com.salect.combination.domain.CartCouponOffer;
import com.salect.combination.domain.CartDiscount;
import com.salect.combination.domain.CombinationItem;
import com.salect.event.domain.CartCoupon;
import com.salect.wishlist.dto.WishlistItemResponse;
import java.util.List;

/** 조합을 계산하는 데 필요한 값과, 그 값을 계산용으로 바꾸는 방법. 예산을 정하지 않았으면 budget은 null이다. */
record CombinationInput(
        Integer budget, List<WishlistItemResponse> items, List<CartCoupon> coupons) {

    CartDiscount toCartDiscount() {
        return new CartDiscount(coupons.stream().map(CombinationInput::toOffer).toList());
    }

    boolean isCartCouponAvailable() {
        return !coupons.isEmpty();
    }

    static List<CombinationItem> toCombinationItems(List<WishlistItemResponse> items) {
        return items.stream().map(CombinationInput::toCombinationItem).toList();
    }

    private static CombinationItem toCombinationItem(WishlistItemResponse item) {
        Integer discountRate = item.priceComparison().discountRate();
        return new CombinationItem(
                item.id(),
                item.category(),
                item.salePrice(),
                discountRate == null ? 0 : discountRate,
                item.isMustBuy());
    }

    private static CartCouponOffer toOffer(CartCoupon coupon) {
        return new CartCouponOffer(
                coupon.getMinAmount(),
                coupon.getMinCount(),
                coupon.getDiscountAmount(),
                coupon.getDiscountRate(),
                coupon.getMaxDiscountAmount(),
                coupon.getValidUntil(),
                coupon.getCollectedAt());
    }
}
