package com.salect.combination.service;

import com.salect.combination.domain.CartCouponOffer;
import com.salect.combination.domain.CartDiscount;
import com.salect.combination.domain.Combination;
import com.salect.combination.domain.CombinationItem;
import com.salect.combination.domain.UnitPricing;
import com.salect.combination.dto.SampleCombinationItemRequest;
import com.salect.combination.dto.SampleCombinationItemResponse;
import com.salect.event.domain.CartCoupon;
import com.salect.product.service.PriceComparison;
import java.util.List;
import java.util.stream.IntStream;

/** 예시 조합을 계산하는 데 필요한 값과, 그 값을 계산용과 응답으로 바꾸는 방법. comparisons는 items와 순서가 같다. */
record SampleCombinationInput(
        UnitPricing unitPricing,
        List<SampleItem> items,
        List<PriceComparison> comparisons,
        List<CartCoupon> cartCoupons) {

    CartDiscount toCartDiscount() {
        return new CartDiscount(cartCoupons.stream().map(CartCouponOffer::from).toList());
    }

    boolean isCartCouponAvailable() {
        return !cartCoupons.isEmpty();
    }

    /** 저장된 번호가 없으므로 items에서의 자리를 번호로 쓴다. */
    List<CombinationItem> toCombinationItems() {
        return IntStream.range(0, items.size()).mapToObj(this::toCombinationItem).toList();
    }

    List<SampleCombinationItemResponse> toItemResponses(Combination combination) {
        List<Integer> expectedPrices = combination.expectedPrices();
        return IntStream.range(0, expectedPrices.size())
                .mapToObj(
                        i ->
                                toItemResponse(
                                        items.get(combination.items().get(i).id().intValue()),
                                        expectedPrices.get(i)))
                .toList();
    }

    private CombinationItem toCombinationItem(int index) {
        SampleCombinationItemRequest product = items.get(index).product();
        return CombinationItem.of(
                (long) index,
                product.category(),
                product.salePrice(),
                product.couponPrice(),
                comparisons.get(index).discountRate(),
                false,
                unitPricing);
    }

    private static SampleCombinationItemResponse toItemResponse(
            SampleItem item, int expectedPrice) {
        SampleCombinationItemRequest product = item.product();
        return new SampleCombinationItemResponse(
                item.requestIndex(),
                item.isSample(),
                product.brand(),
                product.name(),
                product.category(),
                product.salePrice(),
                expectedPrice);
    }
}
