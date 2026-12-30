package com.salect.combination.domain;

/** 쿠폰 한 장을 쓰거나 쓰지 않을 때, 결제 금액이 예산에 드는 장바구니의 등급 할인 전 합계의 최솟값과 단가 합계의 최댓값. */
record AffordableRange(long minTotalBeforeGradeDiscount, long maxUnitPriceTotal) {

    /** 쿠폰의 최소 금액을 채워야 하는지. */
    boolean hasMinimum() {
        return minTotalBeforeGradeDiscount > 0;
    }

    /** 이미 담은 상품을 뺀, 더 담을 상품의 범위. */
    AffordableRange minus(CartTotals cart) {
        return new AffordableRange(
                Math.max(0, minTotalBeforeGradeDiscount - cart.totalBeforeGradeDiscount()),
                maxUnitPriceTotal - cart.unitPriceTotal());
    }
}
