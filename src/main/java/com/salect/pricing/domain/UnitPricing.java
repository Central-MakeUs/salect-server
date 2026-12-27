package com.salect.pricing.domain;

/** 상품 쿠폰과 등급 할인을 뺀 상품 하나의 단가를 계산한다. 등급 할인율은 0.01% 단위의 정수다(0.5%면 50). */
public record UnitPricing(int gradeDiscountBasisPoints) {

    private static final int BASIS_POINTS = 10_000;

    /** 쿠폰 적용가가 없으면 couponPrice는 null이다. 등급 할인액의 1원 미만은 버린다. */
    public int unitPrice(int salePrice, Integer couponPrice) {
        return priceBeforeGradeDiscount(salePrice, couponPrice)
                - gradeDiscountAmount(salePrice, couponPrice);
    }

    /** 등급 할인액. 쿠폰 적용가가 없으면 couponPrice는 null이다. 1원 미만은 버린다. */
    public int gradeDiscountAmount(int salePrice, Integer couponPrice) {
        long price = priceBeforeGradeDiscount(salePrice, couponPrice);
        return (int) (price * gradeDiscountBasisPoints / BASIS_POINTS);
    }

    /** 상품 쿠폰까지만 적용한 금액. 쿠폰 적용가가 없으면 couponPrice는 null이다. */
    public int priceBeforeGradeDiscount(int salePrice, Integer couponPrice) {
        return couponPrice == null ? salePrice : Math.min(couponPrice, salePrice);
    }
}
