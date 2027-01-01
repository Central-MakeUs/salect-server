package com.salect.combination.domain;

import com.salect.pricing.domain.CartCouponOffer;

/** 예상 결제 금액, 아낀 금액, 주문에 쓴 쿠폰. 쿠폰을 쓰지 않으면 coupon은 null이다. */
public record CartPrice(long paymentAmount, long savedAmount, CartCouponOffer coupon) {}
