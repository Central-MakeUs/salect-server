package com.salect.combination.domain;

/** 아낀 금액을 할인의 종류로 나눈 값. 셋을 더하면 항상 아낀 금액과 같다. */
public record DiscountBreakdown(
        long productCouponDiscountAmount,
        long gradeDiscountAmount,
        long cartCouponDiscountAmount) {}
