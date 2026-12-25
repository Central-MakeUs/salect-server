package com.salect.event.service;

import com.salect.event.domain.CartCoupon;
import com.salect.event.domain.Event;
import com.salect.event.dto.AdminCartCouponRequest;
import com.salect.event.dto.AdminEventRequest;
import com.salect.event.dto.AdminEventResponse;
import com.salect.event.repository.CartCouponRepository;
import com.salect.event.repository.EventRepository;
import com.salect.global.error.BusinessException;
import com.salect.global.error.ErrorCode;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 운영진이 행사와 그 장바구니 쿠폰을 통째로 등록하거나 바꾼다. */
@Service
@RequiredArgsConstructor
public class AdminEventService {

    private final EventRepository eventRepository;
    private final CartCouponRepository cartCouponRepository;
    private final Clock clock;

    /** 요청에 없는 쿠폰은 지운다. 코드가 같은 쿠폰은 id를 유지한 채 값만 바꾼다. */
    @Transactional
    public AdminEventResponse register(String eventCode, AdminEventRequest request) {
        // 컨트롤러의 경로 변수에 @Pattern을 달면 본문 검증 오류까지 다른 예외로 바뀌어 fieldErrors가 빠진다
        if (!eventCode.matches(Event.CODE_REGEX)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE);
        }
        Instant now = clock.instant();
        // 행사 행을 잠근 뒤에 쿠폰을 읽어야, 동시에 온 요청의 쿠폰과 섞이지 않는다
        eventRepository.insertIfAbsent(
                eventCode, request.name(), request.startsAt(), request.endsAt(), now);
        Event event = eventRepository.getByCodeForUpdate(eventCode);
        event.change(request.name(), request.startsAt(), request.endsAt());
        return AdminEventResponse.of(event, replaceCoupons(event.getId(), request.coupons(), now));
    }

    private List<CartCoupon> replaceCoupons(
            Long eventId, List<AdminCartCouponRequest> requests, Instant now) {
        Map<String, CartCoupon> remaining =
                cartCouponRepository.findAllByEventId(eventId).stream()
                        .collect(Collectors.toMap(CartCoupon::getCode, Function.identity()));
        List<CartCoupon> coupons = new ArrayList<>();
        for (AdminCartCouponRequest request : requests) {
            coupons.add(toCoupon(eventId, remaining.remove(request.code()), request, now));
        }
        cartCouponRepository.deleteAll(remaining.values());
        return cartCouponRepository.saveAll(coupons);
    }

    private static CartCoupon toCoupon(
            Long eventId, CartCoupon existing, AdminCartCouponRequest request, Instant now) {
        CartCoupon coupon = existing != null ? existing : new CartCoupon(eventId, request.code());
        coupon.change(
                request.minAmount(),
                request.minCount(),
                request.discountAmount(),
                request.discountRate(),
                request.maxDiscountAmount(),
                request.isStackable(),
                request.validFrom(),
                request.validUntil(),
                now);
        return coupon;
    }
}
