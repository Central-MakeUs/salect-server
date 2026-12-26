package com.salect.combination.service;

import com.salect.coupon.domain.OwnedCoupon;
import com.salect.coupon.service.OwnedCouponService;
import com.salect.event.domain.CartCoupon;
import com.salect.event.service.CartCouponService;
import com.salect.user.service.UserService;
import com.salect.wishlist.dto.WishlistItemResponse;
import com.salect.wishlist.service.WishlistService;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 조합 계산에 필요한 값을 트랜잭션 하나로 읽는다. 계산하는 동안 커넥션을 붙잡지 않도록 계산하는 서비스와 나눴다. */
@Service
@RequiredArgsConstructor
@EnableConfigurationProperties(GradeDiscountProperties.class)
class CombinationInputReader {

    private final WishlistService wishlistService;
    private final CartCouponService cartCouponService;
    private final OwnedCouponService ownedCouponService;
    private final UserService userService;
    private final GradeDiscountProperties gradeDiscountProperties;

    @Transactional(readOnly = true)
    public CombinationInput read(Long userId, Instant now) {
        List<WishlistItemResponse> items = wishlistService.getItems(userId).items();
        List<CartCoupon> cartCoupons = cartCouponService.getValidAt(now);
        List<OwnedCoupon> ownedCoupons = ownedCouponService.getUsableAt(userId, now);
        // 회원을 마지막에 확인하면, 읽는 사이 탈퇴해 빠진 상품과 쿠폰으로 계산하지 않는다
        return new CombinationInput(
                userService.getBudget(userId),
                gradeDiscountProperties.unitPricingOf(userService.getMusinsaGrade(userId)),
                items,
                cartCoupons,
                ownedCoupons);
    }
}
