package com.salect.combination.domain;

import com.salect.wishlist.domain.ProductCategory;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/** 함께 살 상품과 그 금액. 아낀 금액은 등급 할인과 주문 쿠폰 할인의 합이다. */
public record Combination(List<CombinationItem> items, CartPrice price) {

    public static Combination of(List<CombinationItem> items, CartDiscount discount) {
        CartTotals totals = CartTotals.of(items);
        CartPrice cart = discount.price(totals);
        return new Combination(
                items,
                new CartPrice(
                        cart.paymentAmount(),
                        totals.gradeDiscountAmount() + cart.savedAmount(),
                        cart.coupon()));
    }

    /** 서로 다른 분류의 수. */
    int categoryCount() {
        return (int) items.stream().map(CombinationItem::category).distinct().count();
    }

    /** 상품별 추가 할인 예상가. items와 순서가 같고, 합은 예상 결제 금액과 같다. */
    public List<Integer> expectedPrices() {
        int[] unitPrices = items.stream().mapToInt(CombinationItem::unitPrice).toArray();
        long couponDiscount = CartTotals.of(items).unitPriceTotal() - price.paymentAmount();
        return Arrays.stream(ExpectedPriceSplitter.split(unitPrices, couponDiscount))
                .boxed()
                .toList();
    }

    /**
     * 상품 번호별 추가 할인 예상가. 저장해 두고 나중에 비교하는 값이라, 고정 표시로 items의 순서가 바뀌어도 같도록 상품 번호순으로 나눈다. 그래서 {@link
     * #expectedPrices}와 1원씩 다를 수 있다.
     */
    public Map<Long, Integer> expectedPricesById() {
        List<CombinationItem> sorted =
                items.stream().sorted(Comparator.comparing(CombinationItem::id)).toList();
        List<Integer> expectedPrices = new Combination(sorted, price).expectedPrices();
        return IntStream.range(0, sorted.size())
                .boxed()
                .collect(Collectors.toMap(i -> sorted.get(i).id(), expectedPrices::get));
    }

    /** 고정 상품이 없는 분류의 상품은 하나씩이고, 고정 상품이 있는 분류에는 고정 상품만 있는지. */
    boolean isOnePerCategory() {
        Set<ProductCategory> categories =
                items.stream()
                        .filter(CombinationItem::isMustBuy)
                        .map(CombinationItem::category)
                        .collect(Collectors.toCollection(HashSet::new));
        return items.stream()
                .filter(item -> !item.isMustBuy())
                .allMatch(item -> categories.add(item.category()));
    }

    long discountRateTotal() {
        return items.stream().mapToLong(CombinationItem::discountRate).sum();
    }

    public DiscountBreakdown discounts() {
        CartTotals totals = CartTotals.of(items);
        return new DiscountBreakdown(
                totals.gradeDiscountAmount(), totals.unitPriceTotal() - price.paymentAmount());
    }
}
