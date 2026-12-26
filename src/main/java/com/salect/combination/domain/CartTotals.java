package com.salect.combination.domain;

import java.util.List;

/**
 * 장바구니에 담은 상품들의 합계. 주문 쿠폰의 금액 조건은 등급 할인 전 합계로 보고, 할인액과 결제 금액은 단가 합계로 계산한다.
 *
 * @param totalBeforeGradeDiscount 상품 쿠폰까지만 적용한 금액의 합계. 단가 합계보다 작지 않다.
 * @param unitPriceTotal 등급 할인까지 뺀 단가의 합계
 * @param itemSaved 상품별로 아낀 금액의 합계
 */
record CartTotals(
        long totalBeforeGradeDiscount, long unitPriceTotal, long itemSaved, int itemCount) {

    static final CartTotals EMPTY = new CartTotals(0, 0, 0, 0);

    static CartTotals of(List<CombinationItem> items) {
        CartTotals totals = EMPTY;
        for (CombinationItem item : items) {
            totals = totals.plus(item);
        }
        return totals;
    }

    CartTotals plus(CombinationItem item) {
        return new CartTotals(
                totalBeforeGradeDiscount + item.priceBeforeGradeDiscount(),
                unitPriceTotal + item.unitPrice(),
                itemSaved + item.savedAmount(),
                itemCount + 1);
    }

    CartTotals plus(CartTotals other) {
        return new CartTotals(
                totalBeforeGradeDiscount + other.totalBeforeGradeDiscount,
                unitPriceTotal + other.unitPriceTotal,
                itemSaved + other.itemSaved,
                itemCount + other.itemCount);
    }
}
