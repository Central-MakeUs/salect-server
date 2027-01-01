package com.salect.wishlist.service;

import com.salect.coupon.service.OwnedCouponService;
import com.salect.event.service.CartCouponService;
import com.salect.pricing.domain.CartCouponOffer;
import com.salect.pricing.domain.CartCouponOffers;
import com.salect.pricing.service.GradeDiscountProperties;
import com.salect.user.repository.UserRepository;
import com.salect.wishlist.domain.WishlistItem;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 위시리스트 상품 하나에 안내할 주문 쿠폰을 찾는다. 같은 시점의 값을 읽도록 부르는 쪽의 트랜잭션 안에서 쓴다. */
@Component
@RequiredArgsConstructor
class CartCouponFinder {

    private final UserRepository userRepository;
    private final GradeDiscountProperties gradeDiscountProperties;
    private final CartCouponService cartCouponService;
    private final OwnedCouponService ownedCouponService;

    /** 안내할 쿠폰이 없으면 null이다. */
    CartCouponOffer findBest(Long userId, WishlistItem item, Instant now) {
        Integer grade = userRepository.findMusinsaGradeById(userId).orElse(null);
        int expectedPrice =
                gradeDiscountProperties
                        .unitPricingOf(grade)
                        .unitPrice(item.getSalePrice(), item.getCouponPrice());
        return CartCouponOffers.of(
                        cartCouponService.getValidAt(now),
                        ownedCouponService.getUsableAt(userId, now))
                .findBestFor(expectedPrice);
    }
}
