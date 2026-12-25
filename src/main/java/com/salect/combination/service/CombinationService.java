package com.salect.combination.service;

import com.salect.combination.domain.CartCouponOffer;
import com.salect.combination.domain.CartDiscount;
import com.salect.combination.domain.Combination;
import com.salect.combination.domain.CombinationItem;
import com.salect.combination.domain.CombinationKind;
import com.salect.combination.domain.CombinationPicker;
import com.salect.combination.domain.RecommendationStatus;
import com.salect.combination.domain.RecommendedCombinations;
import com.salect.combination.dto.AppliedCartCouponResponse;
import com.salect.combination.dto.CombinationItemResponse;
import com.salect.combination.dto.CombinationRecommendationsResponse;
import com.salect.combination.dto.CombinationResponse;
import com.salect.combination.dto.WishlistAmountResponse;
import com.salect.event.domain.CartCoupon;
import com.salect.wishlist.dto.WishlistItemResponse;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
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
        return new Recommendation(input, now).toResponse();
    }

    /** 읽어 온 값 하나로 상태를 정하고 응답을 만든다. */
    private static final class Recommendation {

        private final Integer budget;
        private final Instant calculatedAt;
        private final Map<Long, WishlistItemResponse> itemsById;
        private final CartDiscount discount;
        private final boolean isCartCouponAvailable;
        private final Combination wishlist;

        Recommendation(CombinationInput input, Instant calculatedAt) {
            this.budget = input.budget();
            this.calculatedAt = calculatedAt;
            this.itemsById =
                    input.items().stream()
                            .collect(
                                    Collectors.toMap(
                                            WishlistItemResponse::id, Function.identity()));
            this.discount =
                    new CartDiscount(
                            input.coupons().stream().map(Recommendation::toOffer).toList());
            this.isCartCouponAvailable = !input.coupons().isEmpty();
            this.wishlist =
                    Combination.of(
                            input.items().stream().map(Recommendation::toItem).toList(), discount);
        }

        CombinationRecommendationsResponse toResponse() {
            if (budget == null) {
                return respond(RecommendationStatus.BUDGET_REQUIRED, false, List.of());
            }
            if (wishlist.items().isEmpty()) {
                return respond(RecommendationStatus.EMPTY_WISHLIST, false, List.of());
            }
            Combination mustBuys =
                    Combination.of(
                            wishlist.items().stream().filter(CombinationItem::isMustBuy).toList(),
                            discount);
            if (mustBuys.price().paymentAmount() > budget) {
                return respond(
                        RecommendationStatus.MUST_BUY_OVER_BUDGET,
                        false,
                        List.of(toResponse(CombinationKind.MUST_BUY_ONLY, mustBuys)));
            }
            Optional<RecommendedCombinations> picked =
                    new CombinationPicker(discount).pick(wishlist.items(), budget);
            if (picked.isEmpty()) {
                return respond(RecommendationStatus.NO_AFFORDABLE_COMBINATION, false, List.of());
            }
            RecommendedCombinations combinations = picked.get();
            return respond(
                    RecommendationStatus.RECOMMENDED,
                    combinations.isAllSame(),
                    List.of(
                            toResponse(CombinationKind.MAX_DISCOUNT, combinations.maxDiscount()),
                            toResponse(CombinationKind.MAX_COUNT, combinations.maxCount()),
                            toResponse(CombinationKind.VARIETY, combinations.variety())));
        }

        private CombinationRecommendationsResponse respond(
                RecommendationStatus status,
                boolean isSameForAllKinds,
                List<CombinationResponse> combinations) {
            long paymentAmount = wishlist.price().paymentAmount();
            return new CombinationRecommendationsResponse(
                    status,
                    calculatedAt,
                    budget,
                    new WishlistAmountResponse(
                            wishlist.items().size(),
                            paymentAmount,
                            budget == null ? null : budget - paymentAmount),
                    wishlist.items().stream()
                            .map(CombinationItem::salePrice)
                            .min(Integer::compare)
                            .orElse(null),
                    isCartCouponAvailable,
                    isSameForAllKinds,
                    combinations);
        }

        private CombinationResponse toResponse(CombinationKind kind, Combination combination) {
            long paymentAmount = combination.price().paymentAmount();
            CartCouponOffer coupon = combination.price().coupon();
            return new CombinationResponse(
                    kind,
                    paymentAmount,
                    combination.price().savedAmount(),
                    budget - paymentAmount,
                    coupon == null ? null : AppliedCartCouponResponse.from(coupon),
                    combination.items().stream()
                            .map(item -> itemsById.get(item.wishlistItemId()))
                            .map(CombinationItemResponse::from)
                            .toList());
        }

        private static CombinationItem toItem(WishlistItemResponse item) {
            Integer discountRate = item.priceComparison().discountRate();
            return new CombinationItem(
                    item.id(),
                    item.category(),
                    item.salePrice(),
                    discountRate == null ? 0 : discountRate,
                    item.isMustBuy());
        }

        private static CartCouponOffer toOffer(CartCoupon coupon) {
            return new CartCouponOffer(
                    coupon.getMinAmount(),
                    coupon.getMinCount(),
                    coupon.getDiscountAmount(),
                    coupon.getDiscountRate(),
                    coupon.getMaxDiscountAmount(),
                    coupon.getValidUntil(),
                    coupon.getCollectedAt());
        }
    }
}
