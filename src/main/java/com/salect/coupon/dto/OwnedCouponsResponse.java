package com.salect.coupon.dto;

import java.util.List;

/** 보유 쿠폰 전체를 쓸 수 있는 것과 만료된 것으로 나눈다. */
public record OwnedCouponsResponse(
        List<OwnedCouponResponse> usable, List<OwnedCouponResponse> expired) {}
