package com.salect.combination.service;

import com.salect.combination.domain.CartCouponOffer;
import com.salect.combination.domain.CartDiscount;
import com.salect.combination.domain.Combination;
import com.salect.combination.domain.CombinationItem;
import com.salect.combination.dto.SampleCombinationItemRequest;
import com.salect.combination.dto.SampleCombinationItemResponse;
import com.salect.event.domain.CartCoupon;
import com.salect.pricing.domain.UnitPricing;
import com.salect.product.service.PriceComparison;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;

/** 예시 조합을 계산하는 데 필요한 값과, 그 값을 계산용(고정 상품 포함)과 응답으로 바꾸는 방법. comparisons는 items와 순서가 같다. */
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

    /** 저장된 번호가 없으므로 items에서의 자리를 번호로 쓴다. 고정 상품은 많아야 하나다. */
    List<CombinationItem> toCombinationItems(int budget) {
        Optional<Integer> mustBuyIndex = findMustBuyIndex(budget);
        return IntStream.range(0, items.size())
                .mapToObj(i -> toCombinationItem(i, mustBuyIndex.filter(m -> m == i).isPresent()))
                .toList();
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

    /**
     * 보낸 상품 중 하나만 사도 예산에 드는 가장 싼 상품. 더 싼 예시 상품에 밀려 보낸 상품이 추천에서 모두 빠지지 않게 고정한다. 예시 상품이 섞이지 않았으면 고정하지
     * 않는다.
     */
    private Optional<Integer> findMustBuyIndex(int budget) {
        if (items.stream().noneMatch(SampleItem::isSample)) {
            return Optional.empty();
        }
        CartDiscount discount = toCartDiscount();
        return IntStream.range(0, items.size())
                .filter(i -> !items.get(i).isSample())
                .mapToObj(i -> toCombinationItem(i, false))
                .filter(
                        item ->
                                Combination.of(List.of(item), discount).price().paymentAmount()
                                        <= budget)
                .min(Comparator.comparingInt(CombinationItem::unitPrice))
                .map(item -> item.id().intValue());
    }

    private CombinationItem toCombinationItem(int index, boolean isMustBuy) {
        SampleCombinationItemRequest product = items.get(index).product();
        return CombinationItem.of(
                (long) index,
                product.category(),
                product.salePrice(),
                product.couponPrice(),
                comparisons.get(index).discountRate(),
                isMustBuy,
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
                product.couponPrice(),
                expectedPrice);
    }
}
