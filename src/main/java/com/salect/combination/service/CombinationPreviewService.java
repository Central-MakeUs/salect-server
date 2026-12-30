package com.salect.combination.service;

import com.salect.combination.domain.CartPrice;
import com.salect.combination.domain.Combination;
import com.salect.combination.domain.DiscountBreakdown;
import com.salect.combination.dto.AppliedCartCouponResponse;
import com.salect.combination.dto.CombinationPreviewResponse;
import com.salect.wishlist.dto.WishlistItemResponse;
import java.time.Clock;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 회원이 고른 상품들의 예상 금액을 계산한다. 계산은 트랜잭션 밖에서 하고 결과를 저장하지 않는다. */
@Service
@RequiredArgsConstructor
public class CombinationPreviewService {

    private final CombinationInputReader inputReader;
    private final Clock clock;

    /** 같은 번호는 한 번으로 본다. 없는 상품과 남의 상품은 구분하지 않는다. */
    public CombinationPreviewResponse preview(Long userId, List<Long> wishlistItemIds) {
        Instant now = clock.instant();
        CombinationInput input = inputReader.read(userId, now);
        List<WishlistItemResponse> selected = input.select(new HashSet<>(wishlistItemIds));
        Combination combination =
                Combination.of(input.toCombinationItems(selected), input.toCartDiscount());
        CartPrice price = combination.price();
        DiscountBreakdown discounts = combination.discounts();
        Integer budget = input.budget();
        return new CombinationPreviewResponse(
                now,
                budget,
                price.paymentAmount(),
                price.savedAmount(),
                budget == null ? null : budget - price.paymentAmount(),
                discounts.productCouponDiscountAmount(),
                discounts.gradeDiscountAmount(),
                discounts.cartCouponDiscountAmount(),
                input.isCartCouponAvailable(),
                AppliedCartCouponResponse.from(price.coupon()),
                input.toItemResponses(combination));
    }
}
