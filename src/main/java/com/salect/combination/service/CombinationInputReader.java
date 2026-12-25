package com.salect.combination.service;

import com.salect.event.domain.CartCoupon;
import com.salect.event.service.CartCouponService;
import com.salect.user.service.UserService;
import com.salect.wishlist.dto.WishlistItemResponse;
import com.salect.wishlist.service.WishlistService;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 추천에 필요한 값을 트랜잭션 하나로 읽는다. 계산하는 동안 커넥션을 붙잡지 않도록 {@link CombinationService}와 나눴다. */
@Service
@RequiredArgsConstructor
class CombinationInputReader {

    private final WishlistService wishlistService;
    private final CartCouponService cartCouponService;
    private final UserService userService;

    @Transactional(readOnly = true)
    public CombinationInput read(Long userId, Instant now) {
        List<WishlistItemResponse> items = wishlistService.getItems(userId).items();
        List<CartCoupon> coupons = cartCouponService.getValidAt(now);
        // 회원을 마지막에 확인하면, 읽는 사이 탈퇴해 빠진 상품으로 계산하지 않는다
        return new CombinationInput(userService.getBudget(userId), items, coupons);
    }
}
