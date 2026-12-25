package com.salect.event.service;

import com.salect.event.domain.CartCoupon;
import com.salect.event.repository.CartCouponRepository;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 회원의 장바구니에 쓸 수 있는 쿠폰을 찾는다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CartCouponService {

    private final CartCouponRepository cartCouponRepository;

    /** 행사 기간은 보지 않고 쿠폰의 유효 기간만 본다. 먼저 등록한 순서다. */
    public List<CartCoupon> getValidAt(Instant now) {
        return cartCouponRepository.findAllValidAt(now);
    }
}
