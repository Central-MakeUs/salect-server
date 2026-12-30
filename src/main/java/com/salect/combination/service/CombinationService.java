package com.salect.combination.service;

import com.salect.combination.domain.AfterCouponEnds;
import com.salect.combination.domain.CartDiscount;
import com.salect.combination.domain.Combination;
import com.salect.combination.domain.CombinationItem;
import com.salect.combination.domain.DiscountBreakdown;
import com.salect.combination.domain.PickedCombination;
import com.salect.combination.domain.Recommendation;
import com.salect.combination.dto.AppliedCartCouponResponse;
import com.salect.combination.dto.CombinationRecommendationsResponse;
import com.salect.combination.dto.CombinationResponse;
import com.salect.combination.dto.WishlistAmountResponse;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 회원의 예산과 위시리스트로 추천 조합을 계산한다. 계산은 트랜잭션 밖에서 하고 결과를 저장하지 않는다. */
@Service
@RequiredArgsConstructor
public class CombinationService {

    private final CombinationInputReader inputReader;
    private final Clock clock;

    public CombinationRecommendationsResponse recommend(Long userId) {
        Instant now = clock.instant();
        CombinationInput input = inputReader.read(userId, now);
        Integer budget = input.budget();
        CartDiscount discount = input.toCartDiscount();
        List<CombinationItem> items = input.toCombinationItems(input.items());
        Recommendation recommendation = Recommendation.of(budget, items, discount);
        AfterCouponEnds afterCouponEnds = new AfterCouponEnds(budget, items, discount);
        return new CombinationRecommendationsResponse(
                recommendation.status(),
                now,
                budget,
                toWishlistAmount(Combination.of(items, discount), budget),
                items.stream()
                        .map(CombinationItem::priceBeforeGradeDiscount)
                        .min(Integer::compare)
                        .orElse(null),
                input.isCartCouponAvailable(),
                recommendation.isSameForAllKinds(),
                recommendation.combinations().stream()
                        .map(picked -> toResponse(picked, input, afterCouponEnds))
                        .toList());
    }

    private static WishlistAmountResponse toWishlistAmount(Combination wishlist, Integer budget) {
        long paymentAmount = wishlist.price().paymentAmount();
        return new WishlistAmountResponse(
                wishlist.items().size(),
                paymentAmount,
                budget == null ? null : budget - paymentAmount);
    }

    private static CombinationResponse toResponse(
            PickedCombination picked, CombinationInput input, AfterCouponEnds afterCouponEnds) {
        Combination combination = picked.combination();
        DiscountBreakdown discounts = combination.discounts();
        long paymentAmount = combination.price().paymentAmount();
        return new CombinationResponse(
                picked.kind(),
                paymentAmount,
                combination.price().savedAmount(),
                input.budget() - paymentAmount,
                discounts.gradeDiscountAmount(),
                discounts.cartCouponDiscountAmount(),
                AppliedCartCouponResponse.from(combination.price().coupon()),
                input.countBelowLowestPrice(combination),
                afterCouponEnds.itemCount(picked),
                afterCouponEnds.categoryCount(picked),
                input.toItemResponses(combination));
    }
}
