package com.salect.combination.domain;

/** 장바구니의 예상 결제 금액과 아낀 금액. 쿠폰을 쓰지 않으면 coupon은 null이다. */
public record CartPrice(long paymentAmount, long savedAmount, CartCouponOffer coupon) {}
