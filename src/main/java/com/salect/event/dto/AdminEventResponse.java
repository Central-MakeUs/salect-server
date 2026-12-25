package com.salect.event.dto;

import com.salect.event.domain.CartCoupon;
import com.salect.event.domain.Event;
import java.time.Instant;
import java.util.List;

/** 저장된 행사와 쿠폰. 쿠폰은 요청에 적은 순서다. */
public record AdminEventResponse(
        String name, Instant startsAt, Instant endsAt, List<AdminCartCouponResponse> coupons) {

    public static AdminEventResponse of(Event event, List<CartCoupon> coupons) {
        return new AdminEventResponse(
                event.getName(),
                event.getStartsAt(),
                event.getEndsAt(),
                coupons.stream().map(AdminCartCouponResponse::from).toList());
    }
}
