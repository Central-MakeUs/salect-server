package com.salect.combination.domain;

import java.util.Arrays;
import java.util.List;

/** 함께 살 상품과 그 금액. 아낀 금액은 상품별로 아낀 금액과 주문 쿠폰 할인의 합이다. */
public record Combination(List<CombinationItem> items, CartPrice price) {

    public static Combination of(List<CombinationItem> items, CartDiscount discount) {
        CartTotals totals = CartTotals.of(items);
        CartPrice cart = discount.price(totals);
        return new Combination(
                items,
                new CartPrice(
                        cart.paymentAmount(),
                        totals.itemSaved() + cart.savedAmount(),
                        cart.coupon()));
    }

    /** 상품별 추가 할인 예상가. items와 순서가 같고, 합은 예상 결제 금액과 같다. */
    public List<Integer> expectedPrices() {
        int[] unitPrices = items.stream().mapToInt(CombinationItem::unitPrice).toArray();
        long couponDiscount = CartTotals.of(items).unitPriceTotal() - price.paymentAmount();
        return Arrays.stream(ExpectedPriceSplitter.split(unitPrices, couponDiscount))
                .boxed()
                .toList();
    }

    public DiscountBreakdown discounts() {
        CartTotals totals = CartTotals.of(items);
        long gradeDiscount = totals.totalBeforeGradeDiscount() - totals.unitPriceTotal();
        return new DiscountBreakdown(
                totals.itemSaved() - gradeDiscount,
                gradeDiscount,
                totals.unitPriceTotal() - price.paymentAmount());
    }
}
