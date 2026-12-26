package com.salect.combination.service;

import com.salect.combination.domain.CartCouponOffer;
import com.salect.combination.domain.CartDiscount;
import com.salect.combination.domain.Combination;
import com.salect.combination.domain.CombinationItem;
import com.salect.combination.domain.CouponSource;
import com.salect.combination.domain.UnitPricing;
import com.salect.combination.dto.CombinationItemResponse;
import com.salect.coupon.domain.OwnedCoupon;
import com.salect.event.domain.CartCoupon;
import com.salect.global.util.KoreanDate;
import com.salect.wishlist.dto.WishlistItemResponse;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/** 조합을 계산하는 데 필요한 값과, 그 값을 계산용으로 바꾸고 계산한 상품을 응답으로 바꾸는 방법. 예산을 정하지 않았으면 budget은 null이다. */
record CombinationInput(
        Integer budget,
        UnitPricing unitPricing,
        List<WishlistItemResponse> items,
        List<CartCoupon> cartCoupons,
        List<OwnedCoupon> ownedCoupons) {

    /** 할인액이 같으면 앞의 쿠폰을 쓰므로 행사 쿠폰을 먼저 둔다. */
    CartDiscount toCartDiscount() {
        return new CartDiscount(
                Stream.concat(
                                cartCoupons.stream().map(CombinationInput::toOffer),
                                ownedCoupons.stream().map(CombinationInput::toOffer))
                        .toList());
    }

    /** 지금 유효한 행사 쿠폰이 있는지. 보유 쿠폰은 세지 않는다. */
    boolean isCartCouponAvailable() {
        return !cartCoupons.isEmpty();
    }

    List<CombinationItem> toCombinationItems(List<WishlistItemResponse> items) {
        return items.stream().map(this::toCombinationItem).toList();
    }

    List<CombinationItemResponse> toItemResponses(Combination combination) {
        Map<Long, WishlistItemResponse> itemsById =
                items.stream()
                        .collect(Collectors.toMap(WishlistItemResponse::id, Function.identity()));
        List<Integer> expectedPrices = combination.expectedPrices();
        return IntStream.range(0, expectedPrices.size())
                .mapToObj(
                        i ->
                                CombinationItemResponse.from(
                                        itemsById.get(combination.items().get(i).wishlistItemId()),
                                        expectedPrices.get(i)))
                .toList();
    }

    private CombinationItem toCombinationItem(WishlistItemResponse item) {
        Integer discountRate = item.priceComparison().discountRate();
        return new CombinationItem(
                item.id(),
                item.category(),
                item.salePrice(),
                unitPricing.priceBeforeGradeDiscount(item.salePrice(), item.couponPrice()),
                unitPricing.unitPrice(item.salePrice(), item.couponPrice()),
                discountRate == null ? 0 : discountRate,
                item.isMustBuy());
    }

    private static CartCouponOffer toOffer(CartCoupon coupon) {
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

    private static CartCouponOffer toOffer(OwnedCoupon coupon) {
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
}
